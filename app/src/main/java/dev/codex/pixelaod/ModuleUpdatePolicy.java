package dev.codex.pixelaod;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

// Pure GitHub release version comparison, JSON payload parsing, and update checker.
final class ModuleUpdatePolicy {
    static final String REPO_DISPLAY_URL = "github.com/nonlog/pixel-aod-xposed";
    static final String REPO_URL = "https:" + "//github.com/nonlog/pixel-aod-xposed";
    static final String RELEASES_PAGE_URL =
            "https:" + "//github.com/nonlog/pixel-aod-xposed/releases";
    static final String PROXY_LATEST_RELEASE_URL =
            "https:" + "//pixelaod.414222.xyz/latest.json";
    static final String LATEST_RELEASE_API_URL =
            "https:" + "//api.github.com/repos/nonlog/pixel-aod-xposed/releases/latest";
    static final String RELEASES_LIST_API_URL =
            "https:" + "//api.github.com/repos/nonlog/pixel-aod-xposed/releases?per_page=1";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 8000;
    private static final int MAX_BODY_CHARS = 4000;
    private static final Pattern MD_LINK_PATTERN =
            Pattern.compile("\\[([^\\]]+)\\]\\(([^)]+)\\)");
    private static final Pattern MD_BOLD_PATTERN =
            Pattern.compile("\\*\\*([^*]+)\\*\\*");

    private ModuleUpdatePolicy() {
    }

    enum Status {
        UPDATE_AVAILABLE,
        UP_TO_DATE,
        ERROR
    }

    static final class ReleaseInfo {
        final String tagName;
        final String versionName;
        final String title;
        final String body;
        final String htmlUrl;
        final String apkDownloadUrl;
        final String publishedDate;

        ReleaseInfo(String tagName, String versionName, String title, String body,
                String htmlUrl, String apkDownloadUrl, String publishedDate) {
            this.tagName = tagName;
            this.versionName = versionName;
            this.title = title;
            this.body = body;
            this.htmlUrl = htmlUrl;
            this.apkDownloadUrl = apkDownloadUrl;
            this.publishedDate = publishedDate;
        }

        String preferredOpenUrl() {
            if (apkDownloadUrl != null && !apkDownloadUrl.isEmpty()) {
                return apkDownloadUrl;
            }
            if (htmlUrl != null && !htmlUrl.isEmpty()) {
                return htmlUrl;
            }
            return RELEASES_PAGE_URL;
        }
    }

    static final class CheckResult {
        final Status status;
        final ReleaseInfo release;
        final String errorMessage;

        private CheckResult(Status status, ReleaseInfo release, String errorMessage) {
            this.status = status;
            this.release = release;
            this.errorMessage = errorMessage;
        }

        static CheckResult updateAvailable(ReleaseInfo release) {
            return new CheckResult(Status.UPDATE_AVAILABLE, release, "");
        }

        static CheckResult upToDate(ReleaseInfo release) {
            return new CheckResult(Status.UP_TO_DATE, release, "");
        }

        static CheckResult error(String message) {
            return new CheckResult(Status.ERROR, null, message == null ? "" : message);
        }
    }

    static String normalizeVersion(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        while (trimmed.startsWith("v") || trimmed.startsWith("V")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed;
    }

    static int compareVersions(String left, String right) {
        String normLeft = normalizeVersion(left);
        String normRight = normalizeVersion(right);
        if (normLeft.equals(normRight)) {
            return 0;
        }
        String leftBase = stripQualifier(normLeft);
        String rightBase = stripQualifier(normRight);
        String[] leftParts = leftBase.isEmpty() ? new String[0] : leftBase.split("[.]");
        String[] rightParts = rightBase.isEmpty() ? new String[0] : rightBase.split("[.]");
        int maxLen = Math.max(leftParts.length, rightParts.length);
        for (int i = 0; i < maxLen; i++) {
            int lVal = i < leftParts.length ? parseLeadingInt(leftParts[i]) : 0;
            int rVal = i < rightParts.length ? parseLeadingInt(rightParts[i]) : 0;
            if (lVal != rVal) {
                return Integer.compare(lVal, rVal);
            }
        }
        boolean leftHasQualifier = !normLeft.equals(leftBase);
        boolean rightHasQualifier = !normRight.equals(rightBase);
        if (leftHasQualifier != rightHasQualifier) {
            return leftHasQualifier ? -1 : 1;
        }
        return normLeft.compareToIgnoreCase(normRight);
    }

    static boolean isUpdateAvailable(String currentVersion, String latestVersion) {
        String normalizedLatest = normalizeVersion(latestVersion);
        if (normalizedLatest.isEmpty()) {
            return false;
        }
        return compareVersions(normalizedLatest, currentVersion) > 0;
    }

    static ReleaseInfo parseReleaseJson(String json) {
        if (json == null) {
            return null;
        }
        String trimmed = json.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String keyDraft = "draft";
        String keyTagName = "tag_name";
        String keyName = "name";
        String keyBody = "body";
        String keyHtmlUrl = "html_url";
        String keyPublishedAt = "published_at";
        String keyAssets = "assets";
        String empty = "";
        try {
            JSONObject obj;
            if (trimmed.startsWith("[")) {
                JSONArray arr = new JSONArray(trimmed);
                obj = null;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject candidate = arr.optJSONObject(i);
                    if (candidate != null && !candidate.optBoolean(keyDraft, false)) {
                        obj = candidate;
                        break;
                    }
                }
                if (obj == null) {
                    return null;
                }
            } else {
                obj = new JSONObject(trimmed);
                if (obj.optBoolean(keyDraft, false)) {
                    return null;
                }
            }
            String tagName = obj.optString(keyTagName, empty).trim();
            String versionName = normalizeVersion(tagName);
            if (versionName.isEmpty()) {
                return null;
            }
            String title = obj.optString(keyName, empty).trim();
            if (title.isEmpty()) {
                title = tagName;
            }
            String crlf = "\r\n";
            String lf = "\n";
            String body = obj.optString(keyBody, empty).replace(crlf, lf).trim();
            if (body.length() > MAX_BODY_CHARS) {
                body = body.substring(0, MAX_BODY_CHARS).trim() + lf + "...";
            }
            String htmlUrl = obj.optString(keyHtmlUrl, empty).trim();
            if (htmlUrl.isEmpty()) {
                htmlUrl = RELEASES_PAGE_URL;
            }
            String publishedRaw = obj.optString(keyPublishedAt, empty).trim();
            String publishedDate = publishedRaw.length() >= 10
                    ? publishedRaw.substring(0, 10) : publishedRaw;
            String apkUrl = extractApkDownloadUrl(obj.optJSONArray(keyAssets));
            return new ReleaseInfo(
                    tagName, versionName, title, body, htmlUrl, apkUrl, publishedDate);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static CheckResult evaluateRelease(String currentVersion, ReleaseInfo release) {
        if (release == null || release.versionName.isEmpty()) {
            return CheckResult.error("Invalid release metadata");
        }
        if (isUpdateAvailable(currentVersion, release.versionName)) {
            return CheckResult.updateAvailable(release);
        }
        return CheckResult.upToDate(release);
    }

    static String buildProxyUpdateUrl(String currentVersion, int sdkInt, String deviceModel) {
        String version = sanitizeQueryValue(normalizeVersion(currentVersion), 24, "unknown");
        String sdk = sdkInt > 0 ? String.valueOf(sdkInt) : "unknown";
        String model = sanitizeQueryValue(deviceModel, 32, "unknown");
        return PROXY_LATEST_RELEASE_URL
                + "?v=" + encodeQueryValue(version)
                + "&sdk=" + encodeQueryValue(sdk)
                + "&m=" + encodeQueryValue(model);
    }

    static String formatReleaseNotesForDisplay(String rawBody, boolean preferChinese) {
        if (rawBody == null) {
            return "";
        }
        String normalized = rawBody.replace("\r\n", "\n").trim();
        if (normalized.isEmpty()) {
            return "";
        }
        String selected = selectBilingualSection(normalized, preferChinese);
        StringBuilder out = new StringBuilder();
        String[] lines = selected.split("\n");
        boolean lastBlank = true;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                if (!lastBlank && out.length() > 0) {
                    out.append('\n');
                    lastBlank = true;
                }
                continue;
            }
            if (line.startsWith("## Pixel AOD for OPlus v")) {
                continue;
            }
            if (line.startsWith(">")) {
                line = line.substring(1).trim();
            } else if (line.startsWith("#### ")) {
                line = line.substring(5).trim();
            } else if (line.startsWith("### ")) {
                line = line.substring(4).trim();
            } else if (line.startsWith("## ")) {
                line = line.substring(3).trim();
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                line = "\u2022 " + line.substring(2).trim();
            }
            line = stripInlineMarkdown(line);
            if (line.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(line);
            lastBlank = false;
        }
        String formatted = out.toString().trim();
        if (formatted.length() > MAX_BODY_CHARS) {
            formatted = formatted.substring(0, MAX_BODY_CHARS).trim() + "\n...";
        }
        return formatted;
    }

    private static String selectBilingualSection(String normalized, boolean preferChinese) {
        String enMarker = "\n### English";
        String zhMarker = "\n### \u4e2d\u6587";
        String padded = "\n" + normalized;
        int enIdx = padded.indexOf(enMarker);
        int zhIdx = padded.indexOf(zhMarker);
        if (enIdx < 0 || zhIdx < 0) {
            return normalized;
        }
        int firstHeading = Math.min(enIdx, zhIdx);
        String preamble = padded.substring(0, firstHeading).trim();
        String section;
        if (preferChinese) {
            int start = zhIdx + 1;
            int end = enIdx > zhIdx ? enIdx : padded.length();
            section = padded.substring(start, end).trim();
            section = dropFirstLine(section);
        } else {
            int start = enIdx + 1;
            int end = zhIdx > enIdx ? zhIdx : padded.length();
            section = padded.substring(start, end).trim();
            section = dropFirstLine(section);
        }
        if (preamble.isEmpty()) {
            return section;
        }
        return preamble + "\n\n" + section;
    }

    private static String dropFirstLine(String text) {
        int nl = text.indexOf('\n');
        return nl >= 0 ? text.substring(nl + 1).trim() : "";
    }

    private static String stripInlineMarkdown(String line) {
        String cleaned = MD_LINK_PATTERN.matcher(line).replaceAll("$1");
        cleaned = MD_BOLD_PATTERN.matcher(cleaned).replaceAll("$1");
        cleaned = cleaned.replace("`", "");
        return cleaned.trim();
    }

    private static String sanitizeQueryValue(String raw, int maxLen, String fallback) {
        if (raw == null) {
            return fallback;
        }
        StringBuilder sb = new StringBuilder();
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length() && sb.length() < maxLen; i++) {
            char ch = trimmed.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '.' || ch == '_'
                    || ch == '-' || ch == ' ') {
                sb.append(ch);
            }
        }
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private static String encodeQueryValue(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (Throwable ignored) {
            return value.replace(" ", "%20");
        }
    }

    static CheckResult checkForUpdates(String currentVersion) {
        return checkForUpdates(currentVersion, 0, "");
    }

    static CheckResult checkForUpdates(
            String currentVersion, int sdkInt, String deviceModel) {
        try {
            ReleaseInfo release = null;
            try {
                HttpResponse proxyResponse = fetchJson(
                        buildProxyUpdateUrl(currentVersion, sdkInt, deviceModel));
                if (proxyResponse.code >= 200 && proxyResponse.code < 300) {
                    release = parseReleaseJson(proxyResponse.body);
                }
            } catch (Throwable ignored) {
            }
            if (release == null) {
                HttpResponse response = fetchJson(LATEST_RELEASE_API_URL);
                if (response.code == 404) {
                    response = fetchJson(RELEASES_LIST_API_URL);
                }
                if (response.code < 200 || response.code >= 300) {
                    return CheckResult.error("HTTP " + response.code);
                }
                release = parseReleaseJson(response.body);
            }
            if (release == null) {
                return CheckResult.error("No published release found");
            }
            return evaluateRelease(currentVersion, release);
        } catch (Throwable error) {
            String msg = error.getMessage();
            return CheckResult.error(msg != null && !msg.trim().isEmpty()
                    ? msg.trim() : error.getClass().getSimpleName());
        }
    }

    private static String extractApkDownloadUrl(JSONArray assets) {
        if (assets == null) {
            return "";
        }
        String keyName = "name";
        String keyUrl = "browser_download_url";
        String empty = "";
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) {
                continue;
            }
            String name = asset.optString(keyName, empty).trim().toLowerCase(Locale.ROOT);
            String url = asset.optString(keyUrl, empty).trim();
            if (name.endsWith(".apk") && !url.isEmpty()) {
                return url;
            }
        }
        return "";
    }

    private static String stripQualifier(String version) {
        int dash = version.indexOf('-');
        int plus = version.indexOf('+');
        int cut = -1;
        if (dash >= 0 && plus >= 0) {
            cut = Math.min(dash, plus);
        } else if (dash >= 0) {
            cut = dash;
        } else if (plus >= 0) {
            cut = plus;
        }
        return cut >= 0 ? version.substring(0, cut) : version;
    }

    private static int parseLeadingInt(String part) {
        if (part == null || part.isEmpty()) {
            return 0;
        }
        int end = 0;
        while (end < part.length() && Character.isDigit(part.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return 0;
        }
        try {
            return Integer.parseInt(part.substring(0, end));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static final class HttpResponse {
        final int code;
        final String body;

        HttpResponse(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpResponse fetchJson(String endpoint) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setInstanceFollowRedirects(true);
        String headerAccept = "Accept";
        String headerAgent = "User-Agent";
        conn.setRequestProperty(headerAccept, "application/vnd.github+json");
        conn.setRequestProperty(headerAgent, "PixelAOD-Android");
        try {
            int code = conn.getResponseCode();
            InputStream stream = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (stream != null) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append((char) 10);
                    }
                }
            }
            return new HttpResponse(code, sb.toString());
        } finally {
            conn.disconnect();
        }
    }
}
