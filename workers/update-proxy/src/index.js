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

async function recordCheckin(request, env) {
  if (!env.PIXELAOD_STATS) return;
  try {
    const url = new URL(request.url);
    const version = sanitizeParam(url.searchParams.get("v"), 24);
    const sdk = sanitizeParam(url.searchParams.get("sdk"), 8);
    const model = sanitizeParam(url.searchParams.get("m"), 32);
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

export default {
  async fetch(request, env, ctx) {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method Not Allowed", { status: 405 });
    }
    const url = new URL(request.url);
    if (url.pathname === "/stats") {
      return handleStats(request, env);
    }
    if (url.pathname === "/latest.json" || url.pathname === "/") {
      ctx.waitUntil(recordCheckin(request, env));
      const resp = await fetchLatestRelease(env);
      const out = new Response(resp.body, resp);
      out.headers.set("Access-Control-Allow-Origin", "*");
      return out;
    }
    return new Response("Not Found", { status: 404 });
  },
};
