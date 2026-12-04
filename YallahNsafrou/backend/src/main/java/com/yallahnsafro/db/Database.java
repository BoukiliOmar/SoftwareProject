package com.yallahnsafro.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import javax.sql.DataSource;

/**
 * PostgreSQL connection pool + schema setup.
 *
 * Configure with {@code DATABASE_URL} in backend/.env. Both forms work:
 * <ul>
 *   <li>the URL Neon / Supabase show you: {@code postgresql://user:password@host/dbname?sslmode=require}</li>
 *   <li>a JDBC URL: {@code jdbc:postgresql://host:5432/dbname?sslmode=require} plus
 *       {@code DATABASE_USER} / {@code DATABASE_PASSWORD}</li>
 * </ul>
 */
public final class Database implements AutoCloseable {
    public static final String URL_ENV = "DATABASE_URL";

    private final HikariDataSource pool;

    private Database(HikariDataSource pool) { this.pool = pool; }

    /** Returns null when DATABASE_URL is not set. */
    public static Database fromEnv(Map<String, String> env) {
        String raw = env.get(URL_ENV);
        if (raw == null || raw.isBlank()) return null;
        Jdbc j = toJdbc(raw.trim(), env.get("DATABASE_USER"), env.get("DATABASE_PASSWORD"));
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(j.url());
        if (j.user() != null) cfg.setUsername(j.user());
        if (j.password() != null) cfg.setPassword(j.password());
        cfg.setMaximumPoolSize(Integer.parseInt(env.getOrDefault("DATABASE_POOL_SIZE", "5")));
        cfg.setPoolName("yallah-nsafro");
        cfg.setConnectionTimeout(15_000);   // Neon free projects can take a moment to wake up
        cfg.setMaxLifetime(10 * 60_000);
        cfg.setIdleTimeout(2 * 60_000);
        cfg.setMinimumIdle(0);              // let a serverless database scale to zero
        Database db = new Database(new HikariDataSource(cfg));
        db.migrate();
        return db;
    }

    public DataSource dataSource() { return pool; }

    /** Applies src/main/resources/db/schema.sql (idempotent). */
    void migrate() {
        String sql;
        try (InputStream in = Database.class.getResourceAsStream("/db/schema.sql")) {
            if (in == null) throw new IllegalStateException("db/schema.sql missing from the classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        try (Connection c = pool.getConnection(); Statement st = c.createStatement()) {
            for (String stmt : splitStatements(sql)) st.execute(stmt);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not set up the database schema: " + e.getMessage(), e);
        }
    }

    /** Splits on ';' at line ends, dropping "--" comments. The schema has no functions or string literals with ';'. */
    static java.util.List<String> splitStatements(String sql) {
        StringBuilder clean = new StringBuilder();
        for (String line : sql.split("\n")) {
            int c = line.indexOf("--");
            clean.append(c >= 0 ? line.substring(0, c) : line).append('\n');
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String s : clean.toString().split(";")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }

    record Jdbc(String url, String user, String password) {}

    /** Converts postgres(ql)://user:pass@host[:port]/db?params into a JDBC URL + credentials. */
    static Jdbc toJdbc(String raw, String user, String password) {
        if (raw.startsWith("jdbc:")) return new Jdbc(raw, user, password);
        if (!raw.startsWith("postgres://") && !raw.startsWith("postgresql://"))
            throw new IllegalArgumentException("DATABASE_URL must start with postgresql:// or jdbc:postgresql://");
        URI u = URI.create(raw.replaceFirst("^postgres(ql)?://", "http://"));
        String u2 = user, p2 = password;
        if (u.getRawUserInfo() != null) {
            String[] up = u.getRawUserInfo().split(":", 2);
            u2 = URLDecoder.decode(up[0], StandardCharsets.UTF_8);
            if (up.length > 1) p2 = URLDecoder.decode(up[1], StandardCharsets.UTF_8);
        }
        String query = u.getRawQuery();
        // libpq-only options that the JDBC driver does not understand
        if (query != null) {
            query = java.util.Arrays.stream(query.split("&"))
                    .filter(kv -> !kv.startsWith("channel_binding="))
                    .reduce((a, b) -> a + "&" + b).orElse(null);
        }
        String url = "jdbc:postgresql://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "")
                + (u.getRawPath() == null || u.getRawPath().isEmpty() ? "/postgres" : u.getRawPath())
                + (query == null || query.isEmpty() ? "" : "?" + query);
        return new Jdbc(url, u2, p2);
    }

    @Override public void close() { pool.close(); }
}
