package com.yallahnsafro.auth;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Least privilege: every new account is a TRAVELER. Only an ADMIN can promote someone.
 * <pre>
 *   TRAVELER  search live prices, manage own account
 *   SUPPORT   + see accounts, unlock locked accounts            (help desk)
 *   ADMIN     + enable/disable accounts, assign roles, audit log
 * </pre>
 */
public enum Role {
    TRAVELER(EnumSet.of(Permission.SEARCH_LIVE, Permission.ACCOUNT_SELF)),
    SUPPORT(EnumSet.of(Permission.SEARCH_LIVE, Permission.ACCOUNT_SELF,
            Permission.USERS_READ, Permission.USERS_UNLOCK)),
    ADMIN(EnumSet.allOf(Permission.class));

    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) { this.permissions = Collections.unmodifiableSet(permissions); }

    public Set<Permission> permissions() { return permissions; }

    public boolean can(Permission p) { return permissions.contains(p); }

    /** Parses a role name sent by a client; null for anything unknown. */
    public static Role parse(String s) {
        if (s == null) return null;
        try { return Role.valueOf(s.trim().toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { return null; }
    }
}
