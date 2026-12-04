package com.yallahnsafro.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Sliding-window limiter: at most {@code max} attempts per key within {@code window}. In memory, per server. */
public final class LoginThrottle {
    private final int max;
    private final Duration window;
    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    public LoginThrottle(int max, Duration window) {
        this.max = max;
        this.window = window;
    }

    /** Records an attempt; returns false if the key is over its limit (the attempt must be refused). */
    public boolean tryAcquire(String key, Instant now) {
        if (hits.size() > 50_000) cleanup(now);
        Deque<Instant> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            Instant cutoff = now.minus(window);
            while (!q.isEmpty() && !q.peekFirst().isAfter(cutoff)) q.pollFirst();
            if (q.size() >= max) return false;
            q.addLast(now);
            return true;
        }
    }

    private void cleanup(Instant now) {
        Instant cutoff = now.minus(window);
        hits.entrySet().removeIf(e -> {
            synchronized (e.getValue()) { return e.getValue().isEmpty() || !e.getValue().peekLast().isAfter(cutoff); }
        });
    }
}
