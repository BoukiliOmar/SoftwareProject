package com.yallahnsafro.auth;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Sign-up, login, sessions, logout and the admin actions — every security rule of the site lives here,
 * independent of HTTP so it can be unit-tested.
 *
 * <ul>
 *   <li>Passwords: {@link PasswordHasher} (PBKDF2-HMAC-SHA256, 600k iterations), {@link CredentialPolicy}.</li>
 *   <li>Sessions: 256-bit random token; only its SHA-256 is stored. Expire after {@link #IDLE_TIMEOUT}
 *       without activity and at most {@link #ABSOLUTE_TIMEOUT} after login.</li>
 *   <li>Brute force: per-IP and per-e-mail rate limits, and the account is locked for {@link #LOCK_DURATION}
 *       after {@link #MAX_FAILED_LOGINS} wrong passwords in a row.</li>
 *   <li>No account enumeration on login: unknown e-mail, wrong password, disabled or locked account all
 *       get the same message and take the same time.</li>
 *   <li>Least privilege: sign-ups are always {@link Role#TRAVELER}; only an ADMIN can assign roles.</li>
 * </ul>
 */
public final class AuthService {
    public static final Duration IDLE_TIMEOUT = Duration.ofHours(12);
    public static final Duration ABSOLUTE_TIMEOUT = Duration.ofDays(7);
    public static final int MAX_FAILED_LOGINS = 8;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    static final String BAD_LOGIN = "Incorrect email or password.";

    public record LoginResult(User user, String token, Instant expiresAt) {}

    private final UserRepository users;
    private final SessionRepository sessions;
    private final AuditLog audit;
    private final PasswordHasher hasher;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final LoginThrottle loginPerIp = new LoginThrottle(20, Duration.ofMinutes(15));
    private final LoginThrottle loginPerEmail = new LoginThrottle(10, Duration.ofMinutes(15));
    private final LoginThrottle signupPerIp = new LoginThrottle(5, Duration.ofHours(1));

    public AuthService(UserRepository users, SessionRepository sessions, AuditLog audit, PasswordHasher hasher, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.audit = audit;
        this.hasher = hasher;
        this.clock = clock;
    }

    /* ───────────────────────── sign-up / login / logout ───────────────────────── */

    public LoginResult register(String name, String email, String password, String ip, String userAgent) {
        Instant now = clock.instant();
        if (!signupPerIp.tryAcquire("ip:" + ip, now)) throw AuthException.tooMany();
        String n = CredentialPolicy.normalizeName(name);
        String e = CredentialPolicy.normalizeEmail(email);
        CredentialPolicy.checkPassword(password, e);
        User u = new User(UUID.randomUUID(), e, n, hasher.hash(password), Role.TRAVELER, true, 0, null, now, now);
        try {
            users.insert(u);
        } catch (UserRepository.DuplicateEmailException dup) {
            throw new AuthException(409, "An account already exists for this email. Please log in instead.");
        }
        log(u.id(), "SIGNUP", u.id(), ip, null);
        return newSession(u, ip, userAgent, now);
    }

    public LoginResult login(String email, String password, String ip, String userAgent) {
        Instant now = clock.instant();
        if (!loginPerIp.tryAcquire("ip:" + ip, now)) throw AuthException.tooMany();
        String e;
        try { e = CredentialPolicy.normalizeEmail(email); }
        catch (AuthException bad) { throw AuthException.unauthorized(BAD_LOGIN); }
        if (!loginPerEmail.tryAcquire("email:" + e, now)) throw AuthException.tooMany();
        if (password == null || password.isEmpty() || password.length() > CredentialPolicy.MAX_PASSWORD)
            throw AuthException.unauthorized(BAD_LOGIN);

        Optional<User> found = users.findByEmail(e);
        if (found.isEmpty()) {
            hasher.verifyDummy(password);           // same timing as a real check
            log(null, "LOGIN_FAILED", null, ip, "unknown email");
            throw AuthException.unauthorized(BAD_LOGIN);
        }
        User u = found.get();
        boolean ok = hasher.verify(password, u.passwordHash());
        if (!u.enabled() || u.isLocked(now)) {
            log(null, "LOGIN_FAILED", u.id(), ip, !u.enabled() ? "account disabled" : "account locked");
            throw AuthException.unauthorized(BAD_LOGIN);
        }
        if (!ok) {
            int failed = u.failedLogins() + 1;
            Instant lock = failed >= MAX_FAILED_LOGINS ? now.plus(LOCK_DURATION) : null;
            users.update(u.withLoginState(lock != null ? 0 : failed, lock, u.lastLoginAt()));
            log(null, lock != null ? "ACCOUNT_LOCKED" : "LOGIN_FAILED", u.id(), ip, "wrong password");
            throw AuthException.unauthorized(BAD_LOGIN);
        }
        User updated = u.withLoginState(0, null, now);
        if (hasher.needsRehash(u.passwordHash())) updated = updated.withPasswordHash(hasher.hash(password));
        users.update(updated);
        log(u.id(), "LOGIN", u.id(), ip, null);
        return newSession(updated, ip, userAgent, now);
    }

    /** Resolves a session cookie to its user. Empty if missing, unknown, expired, or the account is disabled. */
    public Optional<User> authenticate(String token) {
        if (token == null || token.length() < 32 || token.length() > 128) return Optional.empty();
        String h = PasswordHasher.sha256Hex(token);
        Optional<Session> s = sessions.find(h);
        if (s.isEmpty()) return Optional.empty();
        Instant now = clock.instant();
        Session session = s.get();
        if (!session.expiresAt().isAfter(now) || !session.lastSeenAt().plus(IDLE_TIMEOUT).isAfter(now)) {
            sessions.delete(h);
            return Optional.empty();
        }
        Optional<User> u = users.findById(session.userId()).filter(User::enabled);
        if (u.isEmpty()) { sessions.delete(h); return Optional.empty(); }
        if (session.lastSeenAt().plusSeconds(60).isBefore(now)) sessions.touch(h, now); // limit writes
        return u;
    }

    public void logout(String token, String ip) {
        if (token == null) return;
        String h = PasswordHasher.sha256Hex(token);
        sessions.find(h).ifPresent(s -> log(s.userId(), "LOGOUT", s.userId(), ip, null));
        sessions.delete(h);
    }

    /** Changes the password, logs out every other device, and returns a fresh session for this one. */
    public LoginResult changePassword(User actor, String current, String next, String ip, String userAgent) {
        require(actor, Permission.ACCOUNT_SELF);
        Instant now = clock.instant();
        if (!loginPerEmail.tryAcquire("email:" + actor.email(), now)) throw AuthException.tooMany();
        User fresh = users.findById(actor.id()).orElseThrow(() -> AuthException.unauthorized("Please log in again."));
        if (!hasher.verify(current == null ? "" : current, fresh.passwordHash()))
            throw AuthException.badRequest("Your current password is not correct.");
        CredentialPolicy.checkPassword(next, fresh.email());
        if (next.equals(current)) throw AuthException.badRequest("The new password must be different.");
        User updated = fresh.withPasswordHash(hasher.hash(next));
        users.update(updated);
        sessions.deleteForUser(fresh.id());
        log(fresh.id(), "PASSWORD_CHANGED", fresh.id(), ip, null);
        return newSession(updated, ip, userAgent, now);
    }

    /* ───────────────────────── roles & admin ───────────────────────── */

    public static void require(User actor, Permission p) {
        if (actor == null) throw AuthException.unauthorized("Please log in first.");
        if (!actor.can(p)) throw AuthException.forbidden();
    }

    public List<User> listUsers(User actor, int limit) {
        require(actor, Permission.USERS_READ);
        return users.findAll(Math.max(1, Math.min(limit, 500)));
    }

    public User changeRole(User actor, UUID targetId, Role role, String ip) {
        require(actor, Permission.ROLES_ASSIGN);
        if (role == null) throw AuthException.badRequest("Unknown role.");
        if (actor.id().equals(targetId)) throw AuthException.badRequest("You can't change your own role.");
        User target = users.findById(targetId).orElseThrow(() -> new AuthException(404, "User not found."));
        if (target.role() == role) return target;
        User updated = target.withRole(role);
        users.update(updated);
        log(actor.id(), "ROLE_CHANGED", target.id(), ip, target.role() + " -> " + role);
        return updated;
    }

    public User setEnabled(User actor, UUID targetId, boolean enabled, String ip) {
        require(actor, Permission.USERS_MANAGE);
        if (actor.id().equals(targetId)) throw AuthException.badRequest("You can't disable your own account.");
        User target = users.findById(targetId).orElseThrow(() -> new AuthException(404, "User not found."));
        User updated = target.withEnabled(enabled);
        users.update(updated);
        if (!enabled) sessions.deleteForUser(target.id()); // kicked out immediately
        log(actor.id(), enabled ? "ACCOUNT_ENABLED" : "ACCOUNT_DISABLED", target.id(), ip, null);
        return updated;
    }

    public User unlock(User actor, UUID targetId, String ip) {
        require(actor, Permission.USERS_UNLOCK);
        User target = users.findById(targetId).orElseThrow(() -> new AuthException(404, "User not found."));
        User updated = target.withLoginState(0, null, target.lastLoginAt());
        users.update(updated);
        log(actor.id(), "ACCOUNT_UNLOCKED", target.id(), ip, null);
        return updated;
    }

    public List<AuditLog.Event> auditTrail(User actor, int limit) {
        require(actor, Permission.AUDIT_READ);
        return audit.recent(Math.max(1, Math.min(limit, 500)));
    }

    /**
     * Startup helper: promotes the account with this e-mail to ADMIN (set ADMIN_EMAIL in backend/.env,
     * sign up with that e-mail, restart). Returns true if a promotion happened.
     */
    public boolean bootstrapAdmin(String email) {
        if (email == null || email.isBlank()) return false;
        String e;
        try { e = CredentialPolicy.normalizeEmail(email); } catch (AuthException bad) { return false; }
        Optional<User> u = users.findByEmail(e);
        if (u.isEmpty() || u.get().role() == Role.ADMIN) return false;
        users.update(u.get().withRole(Role.ADMIN));
        log(null, "ROLE_CHANGED", u.get().id(), "startup", u.get().role() + " -> ADMIN (ADMIN_EMAIL)");
        return true;
    }

    public int purgeExpiredSessions() { return sessions.deleteExpired(clock.instant()); }

    /* ───────────────────────── internals ───────────────────────── */

    private LoginResult newSession(User u, String ip, String userAgent, Instant now) {
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant expires = now.plus(ABSOLUTE_TIMEOUT);
        sessions.insert(new Session(PasswordHasher.sha256Hex(token), u.id(), now, now, expires, ip, userAgent));
        return new LoginResult(u, token, expires);
    }

    private void log(UUID actor, String action, UUID target, String ip, String detail) {
        try { audit.record(new AuditLog.Event(clock.instant(), actor, action, target, ip, detail)); }
        catch (RuntimeException ex) { System.err.println("[audit] " + action + " not recorded: " + ex.getMessage()); }
    }
}
