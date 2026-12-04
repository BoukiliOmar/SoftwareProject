package com.yallahnsafro.cache;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryProviderCache implements ProviderCache {
    private record Entry(String json, Instant expiresAt) {}
    private static final int MAX_ENTRIES = 2_000;
    private final Map<String, Entry> map = new ConcurrentHashMap<>();

    @Override public Optional<String> get(String key, Instant now) {
        Entry e = map.get(key);
        return e != null && e.expiresAt().isAfter(now) ? Optional.of(e.json()) : Optional.empty();
    }

    @Override public void put(String key, String provider, String kind, String req, String resp, Instant fetched, Instant expires) {
        if (map.size() >= MAX_ENTRIES) purgeExpired(fetched);
        if (map.size() >= MAX_ENTRIES) map.clear();
        map.put(key, new Entry(resp, expires));
    }

    @Override public int purgeExpired(Instant now) {
        int before = map.size();
        map.values().removeIf(e -> !e.expiresAt().isAfter(now));
        return before - map.size();
    }
}
