package com.yallahnsafro.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.yallahnsafro.auth.AuditLog;
import com.yallahnsafro.auth.AuthException;
import com.yallahnsafro.auth.AuthService;
import com.yallahnsafro.auth.Permission;
import com.yallahnsafro.auth.Role;
import com.yallahnsafro.auth.User;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Account and administration endpoints.
 * <pre>
 *   POST /api/auth/register   {name, email, password}           → 201 {user}   + session cookie
 *   POST /api/auth/login      {email, password}                 → 200 {user}   + session cookie
 *   POST /api/auth/logout                                       → 200 {ok}     cookie cleared
 *   GET  /api/auth/me                                           → 200 {user | null}
 *   POST /api/auth/password   {currentPassword, newPassword}    → 200 {user}   other devices logged out
 *
 *   GET  /api/admin/users                     USERS_READ   (SUPPORT, ADMIN)
 *   POST /api/admin/users/unlock {userId}     USERS_UNLOCK (SUPPORT, ADMIN)
 *   POST /api/admin/users/role   {userId, role}     ROLES_ASSIGN (ADMIN)
 *   POST /api/admin/users/status {userId, enabled}  USERS_MANAGE (ADMIN)
 *   GET  /api/admin/audit                     AUDIT_READ   (ADMIN)
 * </pre>
 * The permission checks themselves are in {@link AuthService}, so they apply whatever calls it.
 */
public final class AuthApi {
    private final AuthService auth;
    private final WebSecurity web;
    private final Clock clock;

    public AuthApi(AuthService auth, WebSecurity web, Clock clock) {
        this.auth = auth;
        this.web = web;
        this.clock = clock;
    }

    /** Returns false if the path is not one of ours. */
    public boolean handle(HttpExchange ex, String method, String path, User user) throws IOException {
        String ip = web.clientIp(ex);
        switch (method + " " + path) {
            case "POST /api/auth/register" -> {
                JsonNode b = WebSecurity.readJson(ex);
                var r = auth.register(WebSecurity.text(b, "name"), WebSecurity.text(b, "email"),
                        WebSecurity.text(b, "password"), ip, web.userAgent(ex));
                web.setSessionCookie(ex, r.token(), r.expiresAt(), clock.instant());
                WebSecurity.sendJson(ex, 201, wrap("user", userJson(r.user(), true)));
            }
            case "POST /api/auth/login" -> {
                JsonNode b = WebSecurity.readJson(ex);
                var r = auth.login(WebSecurity.text(b, "email"), WebSecurity.text(b, "password"), ip, web.userAgent(ex));
                web.setSessionCookie(ex, r.token(), r.expiresAt(), clock.instant());
                WebSecurity.sendJson(ex, 200, wrap("user", userJson(r.user(), true)));
            }
            case "POST /api/auth/logout" -> {
                auth.logout(web.sessionToken(ex), ip);
                web.clearSessionCookie(ex);
                ObjectNode n = WebSecurity.JSON.createObjectNode();
                n.put("ok", true);
                WebSecurity.sendJson(ex, 200, n);
            }
            case "GET /api/auth/me" -> {
                ObjectNode n = WebSecurity.JSON.createObjectNode();
                if (user == null) n.putNull("user"); else n.set("user", userJson(user, true));
                WebSecurity.sendJson(ex, 200, n);
            }
            case "POST /api/auth/password" -> {
                JsonNode b = WebSecurity.readJson(ex);
                var r = auth.changePassword(user, WebSecurity.text(b, "currentPassword"),
                        WebSecurity.text(b, "newPassword"), ip, web.userAgent(ex));
                web.setSessionCookie(ex, r.token(), r.expiresAt(), clock.instant());
                WebSecurity.sendJson(ex, 200, wrap("user", userJson(r.user(), true)));
            }
            case "GET /api/admin/users" -> {
                ObjectNode n = WebSecurity.JSON.createObjectNode();
                ArrayNode arr = n.putArray("users");
                for (User u : auth.listUsers(user, 500)) arr.add(userJson(u, false));
                ArrayNode roles = n.putArray("roles");
                for (Role r : Role.values()) {
                    ObjectNode ro = roles.addObject();
                    ro.put("name", r.name());
                    ArrayNode ps = ro.putArray("permissions");
                    r.permissions().forEach(p -> ps.add(p.name()));
                }
                WebSecurity.sendJson(ex, 200, n);
            }
            case "POST /api/admin/users/role" -> {
                JsonNode b = WebSecurity.readJson(ex);
                User u = auth.changeRole(user, uuid(b), Role.parse(WebSecurity.text(b, "role")), ip);
                WebSecurity.sendJson(ex, 200, wrap("user", userJson(u, false)));
            }
            case "POST /api/admin/users/status" -> {
                JsonNode b = WebSecurity.readJson(ex);
                JsonNode en = b.get("enabled");
                if (en == null || !en.isBoolean()) throw AuthException.badRequest("'enabled' must be true or false.");
                User u = auth.setEnabled(user, uuid(b), en.asBoolean(), ip);
                WebSecurity.sendJson(ex, 200, wrap("user", userJson(u, false)));
            }
            case "POST /api/admin/users/unlock" -> {
                JsonNode b = WebSecurity.readJson(ex);
                User u = auth.unlock(user, uuid(b), ip);
                WebSecurity.sendJson(ex, 200, wrap("user", userJson(u, false)));
            }
            case "GET /api/admin/audit" -> {
                var events = auth.auditTrail(user, 200);
                Map<UUID, String> emails = new HashMap<>();
                for (User u : auth.listUsers(user, 500)) emails.put(u.id(), u.email());
                ObjectNode n = WebSecurity.JSON.createObjectNode();
                ArrayNode arr = n.putArray("events");
                for (AuditLog.Event e : events) {
                    ObjectNode o = arr.addObject();
                    o.put("at", e.at().toString());
                    o.put("action", e.action());
                    o.put("actor", e.actorId() == null ? null : emails.getOrDefault(e.actorId(), e.actorId().toString()));
                    o.put("target", e.targetId() == null ? null : emails.getOrDefault(e.targetId(), e.targetId().toString()));
                    o.put("ip", e.ip());
                    o.put("detail", e.detail());
                }
                WebSecurity.sendJson(ex, 200, n);
            }
            default -> { return false; }
        }
        return true;
    }

    private static UUID uuid(JsonNode b) {
        try { return UUID.fromString(String.valueOf(WebSecurity.text(b, "userId"))); }
        catch (IllegalArgumentException e) { throw AuthException.badRequest("Invalid userId."); }
    }

    private static ObjectNode wrap(String key, ObjectNode v) {
        ObjectNode n = WebSecurity.JSON.createObjectNode();
        n.set(key, v);
        return n;
    }

    /** Public view of an account. Never includes the password hash. */
    private ObjectNode userJson(User u, boolean self) {
        ObjectNode n = WebSecurity.JSON.createObjectNode();
        n.put("id", u.id().toString());
        n.put("name", u.name());
        n.put("email", u.email());
        n.put("role", u.role().name());
        if (self) {
            ArrayNode ps = n.putArray("permissions");
            for (Permission p : u.role().permissions()) ps.add(p.name());
        } else {
            n.put("enabled", u.enabled());
            n.put("locked", u.isLocked(clock.instant()));
            n.put("createdAt", u.createdAt() == null ? null : u.createdAt().toString());
            n.put("lastLoginAt", u.lastLoginAt() == null ? null : u.lastLoginAt().toString());
        }
        return n;
    }
}
