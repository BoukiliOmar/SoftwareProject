package com.yallahnsafro.db;

import com.yallahnsafro.cache.ProviderCache;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;

/** provider_cache table. Cache failures never break a search: they are logged and ignored. */
public class JdbcProviderCache implements ProviderCache {
    private final DataSource ds;

    public JdbcProviderCache(DataSource ds) { this.ds = ds; }

    @Override public Optional<String> get(String key, Instant now) {
        String sql = "SELECT response::text FROM provider_cache WHERE cache_key = ? AND expires_at > ?";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setObject(2, JdbcAuthStore.ts(now));
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty(); }
        } catch (SQLException e) {
            System.err.println("[cache] read failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    @Override public void put(String key, String provider, String kind, String req, String resp, Instant fetched, Instant expires) {
        String sql = "INSERT INTO provider_cache (cache_key, provider, kind, request, response, fetched_at, expires_at) "
                + "VALUES (?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?, ?) "
                + "ON CONFLICT (cache_key) DO UPDATE SET response = EXCLUDED.response, request = EXCLUDED.request, "
                + "fetched_at = EXCLUDED.fetched_at, expires_at = EXCLUDED.expires_at";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, provider);
            ps.setString(3, kind);
            ps.setString(4, req);
            ps.setString(5, resp);
            ps.setObject(6, JdbcAuthStore.ts(fetched));
            ps.setObject(7, JdbcAuthStore.ts(expires));
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[cache] write failed: " + e.getMessage());
        }
    }

    @Override public int purgeExpired(Instant now) {
        try (Connection c = ds.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM provider_cache WHERE expires_at <= ?")) {
            ps.setObject(1, JdbcAuthStore.ts(now));
            return ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[cache] purge failed: " + e.getMessage());
            return 0;
        }
    }
}
