package com.yallahnsafro.auth;

import java.time.Instant;
import java.util.UUID;

/** A login session. {@code tokenHash} is the SHA-256 (hex) of the cookie value — the raw token is never stored. */
public record Session(String tokenHash, UUID userId, Instant createdAt, Instant lastSeenAt, Instant expiresAt,
                      String ip, String userAgent) {
    public Session withLastSeen(Instant t) { return new Session(tokenHash, userId, createdAt, t, expiresAt, ip, userAgent); }
}
