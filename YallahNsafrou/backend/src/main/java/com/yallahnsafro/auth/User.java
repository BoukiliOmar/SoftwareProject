package com.yallahnsafro.auth;

import java.time.Instant;
import java.util.UUID;

/** An account. Immutable: the "with..." methods return changed copies. */
public record User(UUID id, String email, String name, String passwordHash, Role role, boolean enabled,
                   int failedLogins, Instant lockedUntil, Instant createdAt, Instant lastLoginAt) {

    public boolean isLocked(Instant now) { return lockedUntil != null && lockedUntil.isAfter(now); }

    public boolean can(Permission p) { return enabled && role.can(p); }

    public User withRole(Role r) { return new User(id, email, name, passwordHash, r, enabled, failedLogins, lockedUntil, createdAt, lastLoginAt); }
    public User withEnabled(boolean e) { return new User(id, email, name, passwordHash, role, e, failedLogins, lockedUntil, createdAt, lastLoginAt); }
    public User withPasswordHash(String h) { return new User(id, email, name, h, role, enabled, failedLogins, lockedUntil, createdAt, lastLoginAt); }
    public User withLoginState(int failed, Instant locked, Instant lastLogin) {
        return new User(id, email, name, passwordHash, role, enabled, failed, locked, createdAt, lastLogin);
    }
}
