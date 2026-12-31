const REPO = "nonlog/pixel-aod-xposed";
const GITHUB_LATEST_URL = `https://api.github.com/repos/${REPO}/releases/latest`;
const GITHUB_LIST_URL = `https://api.github.com/repos/${REPO}/releases?per_page=1`;
const GITHUB_WEB_LATEST_URL = `https://github.com/${REPO}/releases/latest`;
const CACHE_TTL_SECONDS = 300;
const KV_CACHE_TTL_MS = 10 * 60 * 1000;
const DAY_STATS_TTL_SECONDS = 90 * 24 * 3600;
const SEEN_TTL_SECONDS = 48 * 3600;

function sanitizeParam(raw, maxLen, fallback = "unknown") {
  if (!raw) return fallback;
  const cleaned = String(raw).trim().replace(/[^a-zA-Z0-9._\- ]/g, "").slice(0, maxLen).trim();
  return cleaned || fallback;
}

function utcDayString(date = new Date()) {
  return date.toISOString().slice(0, 10);
}

async function sha256Hex(input) {
  const bytes = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, "0")).join("");
}

function constantTimeEquals(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function fetchViaWebAndRaw() {
  const redirectResp = await fetch(GITHUB_WEB_LATEST_URL, {
    redirect: "manual",
    headers: { "User-Agent": "PixelAOD-UpdateProxy/1.0" },
  });
  const location = redirectResp.headers.get("Location") || "";
  const tagMatch = location.match(/\/releases\/tag\/([^/?#]+)/);
  if (!tagMatch) return null;

  const tag = decodeURIComponent(tagMatch[1]);
  const version = tag.replace(/^[vV]/, "");
  let body = "";
  let publishedAt = "";

  const changelogResp = await fetch(
    `https://raw.githubusercontent.com/${REPO}/${encodeURIComponent(tag)}/CHANGELOG.md`,
    { headers: { "User-Agent": "PixelAOD-UpdateProxy/1.0" } }
  );
  if (changelogResp.ok) {
    const changelog = (await changelogResp.text()).replace(/\r\n/g, "\n");
    const escaped = version.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    const headerRe = new RegExp(`^## \\[${escaped}\\](?:\\s*-\\s*(\\d{4}-\\d{2}-\\d{2}))?[^\\n]*\\n`, "m");
    const hm = headerRe.exec(changelog);
    if (hm) {
      publishedAt = hm[1] ? `${hm[1]}T00:00:00Z` : "";
      const start = hm.index + hm[0].length;
      const nextIdx = changelog.indexOf("\n## [", start);
      body = (nextIdx >= 0 ? changelog.slice(start, nextIdx) : changelog.slice(start)).trim();
    }
  }

  const apkName = `PixelAOD-v${version}-release.apk`;
  return JSON.stringify({
    tag_name: tag,
    name: `Pixel AOD for OPlus v${version}`,
    draft: false,
    prerelease: false,
    published_at: publishedAt,
    html_url: `https://github.com/${REPO}/releases/tag/${tag}`,
    body,
    assets: [
      {
        name: apkName,
        browser_download_url: `https://github.com/${REPO}/releases/download/${tag}/${apkName}`,
      },
    ],
  });
}

async function fetchLatestRelease(env) {
  const cache = caches.default;
  const cacheKey = new Request("https://pixelaod-cache.internal/releases/latest-v2.json");
  const cached = await cache.match(cacheKey);
  if (cached) {
    return cached;
  }

  const kvKey = "cache:latest_release";
  let kvStale = null;
  if (env.PIXELAOD_STATS) {
    try {
      const saved = await env.PIXELAOD_STATS.get(kvKey, "json");
      if (saved && saved.body) {
        if (Date.now() - (saved.ts || 0) < KV_CACHE_TTL_MS) {
          const resp = new Response(saved.body, {
            status: 200,
            headers: {
              "Content-Type": "application/json; charset=utf-8",
              "Cache-Control": `public, max-age=${CACHE_TTL_SECONDS}`,
              "X-PixelAOD-Cache": "KV-HIT",
            },
          });
          await cache.put(cacheKey, resp.clone());
          return resp;
        }
        kvStale = saved.body;
      }
    } catch (_) {}
  }

  let body = null;
  let source = "github-api";
  const headers = {
    Accept: "application/vnd.github+json",
    "User-Agent": "PixelAOD-UpdateProxy/1.0",
  };
  if (env.GITHUB_TOKEN) {
    headers.Authorization = `Bearer ${env.GITHUB_TOKEN}`;
  }

  try {
    let upstream = await fetch(GITHUB_LATEST_URL, { headers });
    if (upstream.status === 404) {
      upstream = await fetch(GITHUB_LIST_URL, { headers });
    }
    if (upstream.ok) {
      body = await upstream.text();
    }
  } catch (_) {}

  if (!body) {
    try {
      body = await fetchViaWebAndRaw();
      source = "github-web-raw";
    } catch (_) {}
  }

  if (!body && kvStale) {
    body = kvStale;
    source = "kv-stale";
  }

  if (!body) {
    return new Response(JSON.stringify({ error: "Upstream unavailable" }), {
      status: 502,
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": "no-store",
      },
    });
  }

  if (env.PIXELAOD_STATS && source !== "kv-stale") {
    try {
      await env.PIXELAOD_STATS.put(kvKey, JSON.stringify({ ts: Date.now(), body }), {
        expirationTtl: 7 * 24 * 3600,
      });
    } catch (_) {}
  }

  const response = new Response(body, {
    status: 200,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": `public, max-age=${CACHE_TTL_SECONDS}`,
      "X-PixelAOD-Cache": source,
    },
  });
  await cache.put(cacheKey, response.clone());
  return response;
}

const SEMVER_RE = /^\d+\.\d+\.\d+(?:[-+][a-zA-Z0-9._-]+)?$/;

async function recordCheckin(request, env) {
  if (!env.PIXELAOD_STATS) return;
  try {
    const ua = request.headers.get("User-Agent") || "";
    if (!ua.startsWith("PixelAOD-Android")) return;

    const url = new URL(request.url);
    const version = sanitizeParam(url.searchParams.get("v"), 24, "");
    const sdkRaw = sanitizeParam(url.searchParams.get("sdk"), 8, "");
    const model = sanitizeParam(url.searchParams.get("m"), 32, "");
    const sdkNum = Number.parseInt(sdkRaw, 10);
    if (!SEMVER_RE.test(version)) return;
    if (!Number.isFinite(sdkNum) || String(sdkNum) !== sdkRaw || sdkNum < 26 || sdkNum > 99) return;
    if (!model || model.toLowerCase() === "unknown") return;
    const sdk = String(sdkNum);
    const day = utcDayString();
    const ip = request.headers.get("CF-Connecting-IP") || "";
    const salt = env.STATS_SALT || "pixelaod-v1";
    const anonHash = (await sha256Hex(`${day}|${salt}|${ip}|${model}|${sdk}`)).slice(0, 16);

    const seenKey = `seen:${day}:${anonHash}`;
    const alreadySeen = (await env.PIXELAOD_STATS.get(seenKey)) !== null;

    const dayKey = `day:${day}`;
    const existing = (await env.PIXELAOD_STATS.get(dayKey, "json")) || {
      date: day,
      hits: 0,
      unique: 0,
      versions: {},
      models: {},
      sdks: {},
    };

    existing.hits = (existing.hits || 0) + 1;
    if (!alreadySeen) {
      existing.unique = (existing.unique || 0) + 1;
      existing.versions[version] = (existing.versions[version] || 0) + 1;
      existing.models[model] = (existing.models[model] || 0) + 1;
      existing.sdks[sdk] = (existing.sdks[sdk] || 0) + 1;
      await env.PIXELAOD_STATS.put(seenKey, "1", { expirationTtl: SEEN_TTL_SECONDS });
    }
    await env.PIXELAOD_STATS.put(dayKey, JSON.stringify(existing), {
      expirationTtl: DAY_STATS_TTL_SECONDS,
    });
  } catch (_) {
    // Best-effort anonymous stats; never fail update checks.
  }
}

async function handleStats(request, env) {
  const expected = env.STATS_TOKEN || "";
  const url = new URL(request.url);
  const auth = request.headers.get("Authorization") || "";
  const bearer = auth.startsWith("Bearer ") ? auth.slice(7).trim() : "";
  const provided = bearer || url.searchParams.get("token") || "";
  if (!expected || !constantTimeEquals(provided, expected)) {
    return new Response(JSON.stringify({ error: "Unauthorized" }), {
      status: 401,
      headers: { "Content-Type": "application/json; charset=utf-8" },
    });
  }

  const daysRaw = parseInt(url.searchParams.get("days") || "14", 10);
  const days = Number.isFinite(daysRaw) ? Math.max(1, Math.min(60, daysRaw)) : 14;
  const now = new Date();
  const series = [];
  const totals = { hits: 0, sum_daily_unique: 0, versions: {}, models: {}, sdks: {} };

  for (let offset = 0; offset < days; offset++) {
    const d = new Date(now.getTime() - offset * 86400_000);
    const key = `day:${utcDayString(d)}`;
    const record = await env.PIXELAOD_STATS.get(key, "json");
    if (!record) continue;
    series.push(record);
    totals.hits += record.hits || 0;
    totals.sum_daily_unique += record.unique || 0;
    for (const [k, v] of Object.entries(record.versions || {})) {
      totals.versions[k] = (totals.versions[k] || 0) + v;
    }
    for (const [k, v] of Object.entries(record.models || {})) {
      totals.models[k] = (totals.models[k] || 0) + v;
    }
    for (const [k, v] of Object.entries(record.sdks || {})) {
      totals.sdks[k] = (totals.sdks[k] || 0) + v;
    }
  }

  return new Response(JSON.stringify({ days, totals, series }, null, 2), {
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function renderDashboardHtml() {
  return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Pixel AOD 统计看板</title>
<style>
  :root {
    --bg: #0f1115; --card: #171a21; --border: #262b36;
    --text: #eceff4; --muted: #8e98a8; --accent: #7aa2f7; --bar: #232a3b;
  }
  @media (prefers-color-scheme: light) {
    :root {
      --bg: #f5f7fb; --card: #ffffff; --border: #e3e8f0;
      --text: #161b26; --muted: #606c80; --accent: #2f6feb; --bar: #eef2f8;
    }
  }
  * { box-sizing: border-box; }
  body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, sans-serif; background: var(--bg); color: var(--text); }
  .wrap { max-width: 880px; margin: 0 auto; padding: 20px 16px 40px; }
  header { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 18px; }
  h1 { font-size: 20px; margin: 0; font-weight: 650; }
  .controls { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
  button, select, input {
    background: var(--card); color: var(--text); border: 1px solid var(--border);
    border-radius: 10px; padding: 8px 12px; font-size: 13px;
  }
  button { cursor: pointer; font-weight: 500; }
  button.primary { background: var(--accent); border-color: var(--accent); color: #fff; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; margin-bottom: 16px; }
  .card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 16px; }
  .kpi-label { font-size: 12px; color: var(--muted); margin-bottom: 6px; }
  .kpi-val { font-size: 26px; font-weight: 700; letter-spacing: -0.5px; }
  .section-title { font-size: 14px; font-weight: 600; margin: 0 0 12px; }
  .chart { display: flex; align-items: flex-end; gap: 6px; height: 150px; padding-top: 12px; overflow-x: auto; }
  .bar-col { flex: 1; min-width: 24px; display: flex; flex-direction: column; align-items: center; gap: 6px; height: 100%; justify-content: flex-end; }
  .bar-val { font-size: 11px; color: var(--muted); }
  .bar-fill { width: 100%; max-width: 34px; background: var(--accent); border-radius: 6px 6px 2px 2px; min-height: 3px; transition: height .2s; }
  .bar-lbl { font-size: 10px; color: var(--muted); white-space: nowrap; }
  .cols { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 12px; margin-top: 16px; }
  .row { margin-bottom: 10px; }
  .row-head { display: flex; justify-content: space-between; font-size: 13px; margin-bottom: 4px; }
  .row-track { height: 7px; background: var(--bar); border-radius: 99px; overflow: hidden; }
  .row-bar { height: 100%; background: var(--accent); border-radius: 99px; }
  .auth { max-width: 420px; margin: 80px auto; }
  .auth input { width: 100%; margin: 12px 0; }
  .err { color: #f7768e; font-size: 13px; margin-top: 8px; }
  .muted { color: var(--muted); font-size: 12px; }
  .hidden { display: none; }
</style>
</head>
<body>
<div class="wrap">
  <div id="authBox" class="card auth hidden">
    <h1 style="margin-bottom:6px">Pixel AOD 统计看板</h1>
    <div class="muted">输入访问令牌后将自动保存在本机浏览器，后续直接打开即可查看。</div>
    <input id="tokenInput" type="password" placeholder="粘贴访问令牌">
    <button id="loginBtn" class="primary" style="width:100%">进入看板</button>
    <div id="authErr" class="err"></div>
  </div>

  <div id="mainBox" class="hidden">
    <header>
      <div>
        <h1>Pixel AOD 活跃统计</h1>
        <div id="updatedAt" class="muted"></div>
      </div>
      <div class="controls">
        <select id="daysSelect">
          <option value="7">近 7 天</option>
          <option value="14" selected>近 14 天</option>
          <option value="30">近 30 天</option>
          <option value="60">近 60 天</option>
        </select>
        <button id="refreshBtn" class="primary">刷新</button>
        <button id="logoutBtn">清除令牌</button>
      </div>
    </header>

    <div class="grid">
      <div class="card"><div class="kpi-label">今日去重活跃 (DAU)</div><div id="kpiToday" class="kpi-val">-</div></div>
      <div class="card"><div class="kpi-label">周期累计日活人次</div><div id="kpiUnique" class="kpi-val">-</div></div>
      <div class="card"><div class="kpi-label">周期总检查次数</div><div id="kpiHits" class="kpi-val">-</div></div>
      <div class="card"><div class="kpi-label">覆盖机型数</div><div id="kpiModels" class="kpi-val">-</div></div>
    </div>

    <div class="card">
      <div class="section-title">每日去重活跃趋势</div>
      <div id="chart" class="chart"></div>
    </div>

    <div class="cols">
      <div class="card"><div class="section-title">版本分布</div><div id="listVersions"></div></div>
      <div class="card"><div class="section-title">机型分布</div><div id="listModels"></div></div>
      <div class="card"><div class="section-title">Android SDK 分布</div><div id="listSdks"></div></div>
    </div>
  </div>
</div>
<script>
const STORAGE_KEY = "pixelaod_stats_token";
function readHashToken() {
  const m = location.hash.match(/token=([^&]+)/);
  if (m) {
    const t = decodeURIComponent(m[1]).trim();
    if (t) {
      localStorage.setItem(STORAGE_KEY, t);
      history.replaceState(null, "", location.pathname + location.search);
      return t;
    }
  }
  return localStorage.getItem(STORAGE_KEY) || "";
}
function renderBreakdown(el, obj) {
  const entries = Object.entries(obj || {}).sort((a, b) => b[1] - a[1]);
  if (!entries.length) { el.innerHTML = '<div class="muted">暂无数据</div>'; return; }
  const max = entries[0][1] || 1;
  el.innerHTML = entries.map(([k, v]) => {
    const pct = Math.max(4, Math.round((v / max) * 100));
    return '<div class="row"><div class="row-head"><span>' + escapeHtml(k) + '</span><span>' + v + '</span></div>' +
      '<div class="row-track"><div class="row-bar" style="width:' + pct + '%"></div></div></div>';
  }).join("");
}
function escapeHtml(s) {
  return String(s).replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}
async function loadStats() {
  const token = localStorage.getItem(STORAGE_KEY) || "";
  if (!token) {
    document.getElementById("mainBox").classList.add("hidden");
    document.getElementById("authBox").classList.remove("hidden");
    return;
  }
  const days = document.getElementById("daysSelect").value;
  const resp = await fetch("/stats?days=" + encodeURIComponent(days), {
    headers: { Authorization: "Bearer " + token }
  });
  if (resp.status === 401) {
    localStorage.removeItem(STORAGE_KEY);
    document.getElementById("mainBox").classList.add("hidden");
    document.getElementById("authBox").classList.remove("hidden");
    document.getElementById("authErr").textContent = "令牌无效，请重新输入。";
    return;
  }
  const data = await resp.json();
  document.getElementById("authBox").classList.add("hidden");
  document.getElementById("mainBox").classList.remove("hidden");
  document.getElementById("updatedAt").textContent = "最后刷新：" + new Date().toLocaleString();

  const series = (data.series || []).slice().reverse();
  const todayStr = new Date().toISOString().slice(0, 10);
  const todayRec = series.find(r => r.date === todayStr);
  document.getElementById("kpiToday").textContent = todayRec ? todayRec.unique : 0;
  document.getElementById("kpiUnique").textContent = data.totals.sum_daily_unique || 0;
  document.getElementById("kpiHits").textContent = data.totals.hits || 0;
  document.getElementById("kpiModels").textContent = Object.keys(data.totals.models || {}).length;

  const chart = document.getElementById("chart");
  if (!series.length) {
    chart.innerHTML = '<div class="muted">暂无数据</div>';
  } else {
    const maxU = Math.max(...series.map(r => r.unique || 0), 1);
    chart.innerHTML = series.map(r => {
      const h = Math.max(4, Math.round(((r.unique || 0) / maxU) * 105));
      return '<div class="bar-col" title="' + r.date + ' · DAU ' + r.unique + ' / 请求 ' + r.hits + '">' +
        '<div class="bar-val">' + r.unique + '</div>' +
        '<div class="bar-fill" style="height:' + h + 'px"></div>' +
        '<div class="bar-lbl">' + r.date.slice(5) + '</div></div>';
    }).join("");
  }
  renderBreakdown(document.getElementById("listVersions"), data.totals.versions);
  renderBreakdown(document.getElementById("listModels"), data.totals.models);
  renderBreakdown(document.getElementById("listSdks"), data.totals.sdks);
}
document.getElementById("loginBtn").onclick = () => {
  const v = document.getElementById("tokenInput").value.trim();
  if (!v) return;
  localStorage.setItem(STORAGE_KEY, v);
  document.getElementById("authErr").textContent = "";
  loadStats();
};
document.getElementById("refreshBtn").onclick = loadStats;
document.getElementById("daysSelect").onchange = loadStats;
document.getElementById("logoutBtn").onclick = () => {
  localStorage.removeItem(STORAGE_KEY);
  loadStats();
};
readHashToken();
loadStats();
</script>
</body>
</html>`;
}

export default {
  async fetch(request, env, ctx) {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method Not Allowed", { status: 405 });
    }
    const url = new URL(request.url);
    if (url.pathname === "/dashboard") {
      return new Response(renderDashboardHtml(), {
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
        },
      });
    }
    if (url.pathname === "/stats") {
      return handleStats(request, env);
    }
    if (url.pathname === "/") {
      return new Response("Pixel AOD Update Proxy\n", {
        headers: { "Content-Type": "text/plain; charset=utf-8", "Cache-Control": "public, max-age=3600" },
      });
    }
    if (url.pathname === "/latest.json") {
      if (request.method === "GET") {
        ctx.waitUntil(recordCheckin(request, env));
      }
      const resp = await fetchLatestRelease(env);
      const out = new Response(resp.body, resp);
      out.headers.set("Access-Control-Allow-Origin", "*");
      return out;
    }
    return new Response("Not Found", { status: 404 });
  },
};
