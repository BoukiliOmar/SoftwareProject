package com.yallahnsafro.cache;

import java.time.Instant;
import java.util.Optional;

/**
 * Stores normalized results from the travel APIs (Duffel flights, LiteAPI hotels) so a repeated search
 * does not call — and spend quota at — the provider again. Values are JSON strings.
 */
public interface ProviderCache {
    Optional<String> get(String key, Instant now);
    void put(String key, String provider, String kind, String requestJson, String responseJson, Instant fetchedAt, Instant expiresAt);
    int purgeExpired(Instant now);
}
