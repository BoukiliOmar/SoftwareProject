package com.yallahnsafro.auth;

/** Fine-grained actions. Endpoints check a permission, never a role name, so roles can evolve. */
public enum Permission {
    /** Call the live Duffel / LiteAPI search endpoints (/api/flights, /api/hotels). */
    SEARCH_LIVE,
    /** Read and change one's own account (profile, password, logout everywhere). */
    ACCOUNT_SELF,
    /** See the list of accounts (no password hashes, ever). */
    USERS_READ,
    /** Unlock an account that was locked after too many failed logins. */
    USERS_UNLOCK,
    /** Enable / disable accounts. */
    USERS_MANAGE,
    /** Change another user's role. */
    ROLES_ASSIGN,
    /** Read the security audit trail. */
    AUDIT_READ
}
