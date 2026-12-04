package com.yallahnsafro.auth;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AuditLog {
    record Event(Instant at, UUID actorId, String action, UUID targetId, String ip, String detail) {}

    void record(Event e);
    /** Newest first. */
    List<Event> recent(int limit);
}
