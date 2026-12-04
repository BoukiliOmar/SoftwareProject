package com.yallahnsafro.db;

import com.yallahnsafro.auth.AuditLog;
import com.yallahnsafro.auth.Role;
import com.yallahnsafro.auth.Session;
import com.yallahnsafro.auth.SessionRepository;
import com.yallahnsafro.auth.User;
import com.yallahnsafro.auth.UserRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * PostgreSQL implementation of users, sessions and the audit log. Every query uses bind parameters
 * ({@code ?}) — user input is never concatenated into SQL, so SQL injection is not possible here.
 */
public class JdbcAuthStore implements UserRepository, SessionRepository, AuditLog {
    private static final String USER_COLS =
            "id, email, display_name, password_hash, role, enabled, failed_logins, locked_until, created_at, last_login_at";

    private final DataSource ds;

    public JdbcAuthStore(DataSource ds) { this.ds = ds; }

    /* ───────── users ───────── */

    @Override public void insert(User u) {
        String sql = "INSERT INTO app_users (" + USER_COLS + ") VALUES (?,?,?,?,?,?,?,?,?,?)";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, u.id());
            ps.setString(2, u.email());
            ps.setString(3, u.name());
            ps.setString(4, u.passwordHash());
            ps.setString(5, u.role().name());
            ps.setBoolean(6, u.enabled());
            ps.setInt(7, u.failedLogins());
            ps.setObject(8, ts(u.lockedUntil()));
            ps.setObject(9, ts(u.createdAt()));
            ps.setObject(10, ts(u.lastLoginAt()));
            ps.executeUpdate();
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) throw new DuplicateEmailException(); // unique_violation
            throw fail(e);
        }
    }

    @Override public Optional<User> findById(UUID id) {
        return one("SELECT " + USER_COLS + " FROM app_users WHERE id = ?", id);
    }

    @Override public Optional<User> findByEmail(String email) {
        return one("SELECT " + USER_COLS + " FROM app_users WHERE email = ?", email);
    }

    @Override public List<User> findAll(int limit) {
        String sql = "SELECT " + USER_COLS + " FROM app_users ORDER BY created_at DESC LIMIT ?";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            List<User> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(user(rs)); }
            return out;
        } catch (SQLException e) { throw fail(e); }
    }

    @Override public void update(User u) {
        String sql = "UPDATE app_users SET display_name=?, password_hash=?, role=?, enabled=?, failed_logins=?, "
                + "locked_until=?, last_login_at=? WHERE id=?";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, u.name());
            ps.setString(2, u.passwordHash());
            ps.setString(3, u.role().name());
            ps.setBoolean(4, u.enabled());
            ps.setInt(5, u.failedLogins());
            ps.setObject(6, ts(u.lockedUntil()));
            ps.setObject(7, ts(u.lastLoginAt()));
            ps.setObject(8, u.id());
            ps.executeUpdate();
        } catch (SQLException e) { throw fail(e); }
    }

    @Override public int count() {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement("SELECT count(*) FROM app_users");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        } catch (SQLException e) { throw fail(e); }
    }

    private Optional<User> one(String sql, Object key) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, key);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Optional.of(user(rs)) : Optional.empty(); }
        } catch (SQLException e) { throw fail(e); }
    }

    private static User user(ResultSet rs) throws SQLException {
        Role role = Role.parse(rs.getString("role"));
        return new User(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("display_name"),
                rs.getString("password_hash"), role == null ? Role.TRAVELER : role, rs.getBoolean("enabled"),
                rs.getInt("failed_logins"), instant(rs, "locked_until"), instant(rs, "created_at"),
                instant(rs, "last_login_at"));
    }

    /* ───────── sessions ───────── */

    @Override public void insert(Session s) {
        String sql = "INSERT INTO user_sessions (token_hash, user_id, created_at, last_seen_at, expires_at, ip, user_agent) "
                + "VALUES (?,?,?,?,?,?,?)";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, s.tokenHash());
            ps.setObject(2, s.userId());
            ps.setObject(3, ts(s.createdAt()));
            ps.setObject(4, ts(s.lastSeenAt()));
            ps.setObject(5, ts(s.expiresAt()));
            ps.setString(6, clip(s.ip(), 64));
            ps.setString(7, clip(s.userAgent(), 255));
            ps.executeUpdate();
        } catch (SQLException e) { throw fail(e); }
    }

    @Override public Optional<Session> find(String tokenHash) {
        String sql = "SELECT token_hash, user_id, created_at, last_seen_at, expires_at, ip, user_agent "
                + "FROM user_sessions WHERE token_hash = ?";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tokenHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Session(rs.getString(1), rs.getObject(2, UUID.class), instant(rs, "created_at"),
                        instant(rs, "last_seen_at"), instant(rs, "expires_at"), rs.getString(6), rs.getString(7)));
            }
        } catch (SQLException e) { throw fail(e); }
    }

    @Override public void touch(String tokenHash, Instant t) {
        exec("UPDATE user_sessions SET last_seen_at = ? WHERE token_hash = ?", ts(t), tokenHash);
    }

    @Override public void delete(String tokenHash) { exec("DELETE FROM user_sessions WHERE token_hash = ?", tokenHash); }

    @Override public void deleteForUser(UUID userId) { exec("DELETE FROM user_sessions WHERE user_id = ?", userId); }

    @Override public int deleteExpired(Instant now) { return exec("DELETE FROM user_sessions WHERE expires_at <= ?", ts(now)); }

    /* ───────── audit ───────── */

    @Override public void record(Event e) {
        exec("INSERT INTO audit_events (at, actor_id, action, target_id, ip, detail) VALUES (?,?,?,?,?,?)",
                ts(e.at()), e.actorId(), e.action(), e.targetId(), clip(e.ip(), 64), clip(e.detail(), 500));
    }

    @Override public List<Event> recent(int limit) {
        String sql = "SELECT at, actor_id, action, target_id, ip, detail FROM audit_events ORDER BY at DESC, id DESC LIMIT ?";
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            List<Event> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new Event(instant(rs, "at"), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6)));
            }
            return out;
        } catch (SQLException e) { throw fail(e); }
    }

    /* ───────── helpers ───────── */

    private int exec(String sql, Object... params) {
        try (Connection c = ds.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            return ps.executeUpdate();
        } catch (SQLException e) { throw fail(e); }
    }

    static OffsetDateTime ts(Instant i) { return i == null ? null : i.atOffset(ZoneOffset.UTC); }

    static Instant instant(ResultSet rs, String col) throws SQLException {
        OffsetDateTime t = rs.getObject(col, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    private static String clip(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max); }

    static IllegalStateException fail(SQLException e) {
        return new IllegalStateException("Database error (" + e.getSQLState() + ")", e);
    }
}
