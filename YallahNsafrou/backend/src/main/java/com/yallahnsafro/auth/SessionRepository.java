package com.yallahnsafro.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SessionRepository {
    void insert(Session s);
    Optional<Session> find(String tokenHash);
    void touch(String tokenHash, Instant lastSeenAt);
    void delete(String tokenHash);
    /** Logs the user out everywhere (password change, account disabled). */
    void deleteForUser(UUID userId);
    int deleteExpired(Instant now);
}
