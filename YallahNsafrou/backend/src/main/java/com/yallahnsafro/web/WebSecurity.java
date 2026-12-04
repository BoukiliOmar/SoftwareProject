package com.yallahnsafro.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.yallahnsafro.auth.AuthException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

/**
 * HTTP-level protections shared by every response:
 * <ul>
 *   <li>Security headers (CSP, no framing, no MIME sniffing, HSTS when served over HTTPS).</li>
 *   <li>Session cookie: HttpOnly (JavaScript can't read it), SameSite=Strict (not sent by other sites),
 *       Secure + "__Host-" prefix (HTTPS only, can't be overwritten by a sub-domain).</li>
 *   <li>CSRF defence for every state-changing request: the Origin header must be this site, and the body
 *       must be JSON (a cross-site HTML form cannot send that).</li>
 *   <li>No CORS headers are ever sent, so other websites cannot read our API responses.</li>
 * </ul>
 */
public final class WebSecurity {
    static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_BODY = 16 * 1024;

    /**
     * @param secureCookies true in production (HTTPS). Only set COOKIE_SECURE=false for local http testing.
     * @param trustProxy    true when running behind a reverse proxy / PaaS that sets X-Forwarded-* headers.
     * @param publicOrigin  e.g. "https://yallahnsafro.com"; when set, it is the only accepted Origin.
     */
    public record Config(boolean secureCookies, boolean trustProxy, String publicOrigin) {
        public static Config fromEnv(Map<String, String> env) {
            boolean secure = !"false".equalsIgnoreCase(env.getOrDefault("COOKIE_SECURE", "true").trim());
            boolean proxy = "true".equalsIgnoreCase(env.getOrDefault("TRUST_PROXY", "false").trim());
            String origin = env.getOrDefault("PUBLIC_ORIGIN", "").trim().replaceAll("/+$", "");
            return new Config(secure, proxy, origin.isEmpty() ? null : origin.toLowerCase(Locale.ROOT));
        }
        public String cookieName() { return secureCookies ? "__Host-yn_session" : "yn_session"; }
    }

    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
            "font-src https://fonts.gstatic.com",
            "img-src 'self' data: https://images.unsplash.com",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    private final Config cfg;

    public WebSecurity(Config cfg) { this.cfg = cfg; }

    public Config config() { return cfg; }

    public void applyHeaders(HttpExchange ex) {
        var h = ex.getResponseHeaders();
        h.set("Content-Security-Policy", CSP);
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        h.set("Referrer-Policy", "strict-origin-when-cross-origin");
        h.set("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()");
        h.set("Cross-Origin-Opener-Policy", "same-origin");
        if (cfg.secureCookies()) h.set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
    }

    /** CSRF check for POST/PUT/PATCH/DELETE. Throws 403 if the request did not come from our own pages. */
    public void checkSameOrigin(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null || origin.isBlank() || "null".equals(origin)) {
            String referer = ex.getRequestHeaders().getFirst("Referer");
            origin = referer == null ? null : originOf(referer);
        }
        if (origin == null || !isOwnOrigin(origin.toLowerCase(Locale.ROOT).replaceAll("/+$", ""), ex))
            throw new AuthException(403, "Request blocked: it did not come from this website.");
        String ct = ex.getRequestHeaders().getFirst("Content-Type");
        if (ct == null || !ct.toLowerCase(Locale.ROOT).startsWith("application/json"))
            throw new AuthException(415, "Requests must be sent as JSON.");
    }

    private boolean isOwnOrigin(String origin, HttpExchange ex) {
        if (cfg.publicOrigin() != null) return origin.equals(cfg.publicOrigin());
        String host = cfg.trustProxy() && ex.getRequestHeaders().getFirst("X-Forwarded-Host") != null
                ? ex.getRequestHeaders().getFirst("X-Forwarded-Host") : ex.getRequestHeaders().getFirst("Host");
        if (host == null) return false;
        String originHost = originOf(origin);
        if (originHost == null) return false;
        String hostOnly = originHost.substring(originHost.indexOf("://") + 3);
        return hostOnly.equalsIgnoreCase(host.split(",")[0].trim());
    }

    private static String originOf(String url) {
        try {
            URI u = URI.create(url.trim());
            if (u.getScheme() == null || u.getHost() == null) return null;
            return u.getScheme() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "");
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public String clientIp(HttpExchange ex) {
        if (cfg.trustProxy()) {
            String xff = ex.getRequestHeaders().getFirst("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        }
        return ex.getRemoteAddress().getAddress().getHostAddress();
    }

    public String userAgent(HttpExchange ex) {
        String ua = ex.getRequestHeaders().getFirst("User-Agent");
        return ua == null ? "" : ua;
    }

    /* ───────── session cookie ───────── */

    public String sessionToken(HttpExchange ex) {
        var all = ex.getRequestHeaders().get("Cookie");
        if (all == null) return null;
        String want = cfg.cookieName() + "=";
        for (String header : all)
            for (String part : header.split(";")) {
                String p = part.trim();
                if (p.startsWith(want)) return p.substring(want.length());
            }
        return null;
    }

    public void setSessionCookie(HttpExchange ex, String token, Instant expiresAt, Instant now) {
        long maxAge = Math.max(0, Duration.between(now, expiresAt).getSeconds());
        ex.getResponseHeaders().add("Set-Cookie", cookie(token, maxAge));
    }

    public void clearSessionCookie(HttpExchange ex) {
        ex.getResponseHeaders().add("Set-Cookie", cookie("", 0));
    }

    private String cookie(String value, long maxAge) {
        return cfg.cookieName() + "=" + value + "; Path=/; Max-Age=" + maxAge + "; HttpOnly; SameSite=Strict"
                + (cfg.secureCookies() ? "; Secure" : "");
    }

    /* ───────── JSON in / out ───────── */

    public static JsonNode readJson(HttpExchange ex) {
        try (InputStream in = ex.getRequestBody()) {
            byte[] body = in.readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) throw new AuthException(413, "Request too large.");
            if (body.length == 0) return JSON.createObjectNode();
            JsonNode n = JSON.readTree(body);
            if (n == null || !n.isObject()) throw AuthException.badRequest("Expected a JSON object.");
            return n;
        } catch (IOException e) {
            throw AuthException.badRequest("Malformed JSON.");
        }
    }

    public static String text(JsonNode body, String field) {
        JsonNode v = body.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    public static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }
}
