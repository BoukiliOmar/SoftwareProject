package com.yallahnsafro.auth;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Users, sessions and audit events kept in memory. Used by the unit tests and when no DATABASE_URL is
 * set (local development only: everything is lost on restart, and the server says so at startup).
 */
public class InMemoryAuthStore implements UserRepository, SessionRepository, AuditLog {
    private final Map<UUID, User> users = new ConcurrentHashMap<>();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final List<Event> events = new ArrayList<>();

    /* users */
    @Override public synchronized void insert(User u) {
        if (users.values().stream().anyMatch(x -> x.email().equals(u.email()))) throw new DuplicateEmailException();
        users.put(u.id(), u);
    }
    @Override public Optional<User> findById(UUID id) { return Optional.ofNullable(users.get(id)); }
    @Override public Optional<User> findByEmail(String email) {
        return users.values().stream().filter(u -> u.email().equals(email)).findFirst();
    }
    @Override public List<User> findAll(int limit) {
        return users.values().stream().sorted(Comparator.comparing(User::createdAt).reversed()).limit(limit).toList();
    }
    @Override public void update(User u) { users.computeIfPresent(u.id(), (k, old) -> u); }
    @Override public int count() { return users.size(); }

    /* sessions */
    @Override public void insert(Session s) { sessions.put(s.tokenHash(), s); }
    @Override public Optional<Session> find(String h) { return Optional.ofNullable(sessions.get(h)); }
    @Override public void touch(String h, Instant t) { sessions.computeIfPresent(h, (k, s) -> s.withLastSeen(t)); }
    @Override public void delete(String h) { sessions.remove(h); }
    @Override public void deleteForUser(UUID userId) { sessions.values().removeIf(s -> s.userId().equals(userId)); }
    @Override public int deleteExpired(Instant now) {
        int before = sessions.size();
        sessions.values().removeIf(s -> !s.expiresAt().isAfter(now));
        return before - sessions.size();
    }

    /* audit */
    @Override public synchronized void record(Event e) { events.add(e); }
    @Override public synchronized List<Event> recent(int limit) {
        List<Event> out = new ArrayList<>(events);
        java.util.Collections.reverse(out);
        return out.subList(0, Math.min(limit, out.size()));
    }
}
