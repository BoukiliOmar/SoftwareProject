package com.yallahnsafro.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthServiceTest {
    static final String PW = "a long travel sentence";

    /** A clock the test can move forward. */
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    TestClock clock;
    InMemoryAuthStore store;
    AuthService auth;

    @BeforeEach void setUp() {
        clock = new TestClock();
        store = new InMemoryAuthStore();
        auth = new AuthService(store, store, store, new PasswordHasher(1_000), clock);
    }

    @Test void signupIsAlwaysTravelerAndStoresNoPlainPassword() {
        var r = auth.register("Salma Benali", "Salma@Example.com ", PW, "1.1.1.1", "ua");
        assertEquals(Role.TRAVELER, r.user().role());
        assertEquals("salma@example.com", r.user().email());
        assertFalse(r.user().passwordHash().contains(PW));
        assertTrue(r.user().passwordHash().startsWith("pbkdf2-sha256$"));
        assertTrue(auth.authenticate(r.token()).isPresent());
    }

    @Test void sessionTokenIsStoredOnlyAsHash() {
        var r = auth.register("Salma Benali", "salma@example.com", PW, "1.1.1.1", "ua");
        assertTrue(store.find(r.token()).isEmpty());
        assertTrue(store.find(PasswordHasher.sha256Hex(r.token())).isPresent());
    }

    @Test void duplicateEmailRejected() {
        auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        AuthException e = assertThrows(AuthException.class, () -> auth.register("Other", "SALMA@example.com", PW, "1.1.1.2", "ua"));
        assertEquals(409, e.status());
    }

    @Test void weakPasswordsRejected() {
        assertThrows(AuthException.class, () -> auth.register("Salma", "salma@example.com", "short", "1.1.1.1", "ua"));
        assertThrows(AuthException.class, () -> auth.register("Salma", "salma@example.com", "password1234", "1.1.1.1", "ua"));
        assertThrows(AuthException.class, () -> auth.register("Salma", "salma@example.com", "aaaaaaaaaaaaaa", "1.1.1.1", "ua"));
        assertThrows(AuthException.class, () -> auth.register("Salma", "salmabenali@example.com", "my salmabenali pw", "1.1.1.1", "ua"));
    }

    @Test void wrongPasswordAndUnknownEmailGiveTheSameAnswer() {
        auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        AuthException wrong = assertThrows(AuthException.class, () -> auth.login("salma@example.com", "wrong password!!", "2.2.2.2", "ua"));
        AuthException unknown = assertThrows(AuthException.class, () -> auth.login("nobody@example.com", PW, "2.2.2.3", "ua"));
        assertEquals(401, wrong.status());
        assertEquals(wrong.status(), unknown.status());
        assertEquals(wrong.getMessage(), unknown.getMessage());
    }

    @Test void accountLocksAfterRepeatedFailuresAndSupportCanUnlock() {
        var u = auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua").user();
        for (int i = 0; i < AuthService.MAX_FAILED_LOGINS; i++) {
            String ip = "3.3.3." + i; // different IPs so the per-IP limiter is not what stops us
            assertThrows(AuthException.class, () -> auth.login("salma@example.com", "wrong password!!", ip, "ua"));
        }
        assertTrue(store.findById(u.id()).orElseThrow().isLocked(clock.instant()));
        // even the right password is refused while locked
        assertThrows(AuthException.class, () -> auth.login("salma@example.com", PW, "4.4.4.4", "ua"));

        User support = promote("help@example.com", Role.SUPPORT);
        auth.unlock(support, u.id(), "9.9.9.9");
        assertNotNull(auth.login("salma@example.com", PW, "4.4.4.5", "ua").token());
    }

    @Test void perIpRateLimit() {
        auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        int refused = 0;
        for (int i = 0; i < 25; i++) {
            try { auth.login("x" + i + "@example.com", "whatever password", "5.5.5.5", "ua"); }
            catch (AuthException e) { if (e.status() == 429) refused++; }
        }
        assertTrue(refused >= 5, "requests over the per-IP limit must get 429");
    }

    @Test void sessionsExpireWhenIdleAndOnLogout() {
        var r = auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        clock.advance(AuthService.IDLE_TIMEOUT.plusMinutes(1));
        assertTrue(auth.authenticate(r.token()).isEmpty());

        var r2 = auth.login("salma@example.com", PW, "1.1.1.1", "ua");
        auth.logout(r2.token(), "1.1.1.1");
        assertTrue(auth.authenticate(r2.token()).isEmpty());
    }

    @Test void sessionsHaveAnAbsoluteLifetime() {
        var r = auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        for (int h = 0; h < 24 * 7 + 1; h += 6) { clock.advance(Duration.ofHours(6)); auth.authenticate(r.token()); }
        assertTrue(auth.authenticate(r.token()).isEmpty());
    }

    @Test void passwordChangeLogsOutOtherDevices() {
        var r = auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        var other = auth.login("salma@example.com", PW, "1.1.1.2", "phone");
        var fresh = auth.changePassword(r.user(), PW, "another long sentence", "1.1.1.1", "ua");
        assertTrue(auth.authenticate(other.token()).isEmpty());
        assertTrue(auth.authenticate(r.token()).isEmpty());
        assertTrue(auth.authenticate(fresh.token()).isPresent());
        assertThrows(AuthException.class, () -> auth.login("salma@example.com", PW, "1.1.1.3", "ua"));
    }

    @Test void travelersCannotUseAdminFunctions() {
        User t = auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua").user();
        User other = auth.register("Omar", "omar@example.com", PW, "1.1.1.2", "ua").user();
        assertEquals(403, assertThrows(AuthException.class, () -> auth.listUsers(t, 10)).status());
        assertEquals(403, assertThrows(AuthException.class, () -> auth.changeRole(t, t.id(), Role.ADMIN, "ip")).status());
        assertEquals(403, assertThrows(AuthException.class, () -> auth.setEnabled(t, other.id(), false, "ip")).status());
        assertEquals(403, assertThrows(AuthException.class, () -> auth.auditTrail(t, 10)).status());
        assertEquals(401, assertThrows(AuthException.class, () -> AuthService.require(null, Permission.SEARCH_LIVE)).status());
    }

    @Test void supportCanReadAndUnlockButNotAssignRolesOrDisable() {
        User s = promote("help@example.com", Role.SUPPORT);
        User t = auth.register("Omar", "omar@example.com", PW, "1.1.1.2", "ua").user();
        assertFalse(auth.listUsers(s, 10).isEmpty());
        assertEquals(403, assertThrows(AuthException.class, () -> auth.changeRole(s, t.id(), Role.SUPPORT, "ip")).status());
        assertEquals(403, assertThrows(AuthException.class, () -> auth.setEnabled(s, t.id(), false, "ip")).status());
        assertEquals(403, assertThrows(AuthException.class, () -> auth.auditTrail(s, 10)).status());
    }

    @Test void adminAssignsRolesAndDisablingKicksUserOut() {
        User a = promote("admin@example.com", Role.ADMIN);
        var t = auth.register("Omar", "omar@example.com", PW, "1.1.1.2", "ua");
        assertEquals(Role.SUPPORT, auth.changeRole(a, t.user().id(), Role.SUPPORT, "ip").role());
        auth.setEnabled(a, t.user().id(), false, "ip");
        assertTrue(auth.authenticate(t.token()).isEmpty());
        assertThrows(AuthException.class, () -> auth.login("omar@example.com", PW, "1.1.1.9", "ua"));
        assertFalse(auth.auditTrail(a, 50).isEmpty());
    }

    @Test void adminCannotDemoteOrDisableThemselves() {
        User a = promote("admin@example.com", Role.ADMIN);
        assertEquals(400, assertThrows(AuthException.class, () -> auth.changeRole(a, a.id(), Role.TRAVELER, "ip")).status());
        assertEquals(400, assertThrows(AuthException.class, () -> auth.setEnabled(a, a.id(), false, "ip")).status());
    }

    @Test void bootstrapAdminPromotesExistingAccountOnly() {
        assertFalse(auth.bootstrapAdmin("nobody@example.com"));
        auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        assertTrue(auth.bootstrapAdmin(" SALMA@example.com "));
        assertEquals(Role.ADMIN, store.findByEmail("salma@example.com").orElseThrow().role());
        assertFalse(auth.bootstrapAdmin("salma@example.com"));
    }

    @Test void forgedOrMalformedTokensAreRejected() {
        auth.register("Salma", "salma@example.com", PW, "1.1.1.1", "ua");
        assertTrue(auth.authenticate(null).isEmpty());
        assertTrue(auth.authenticate("short").isEmpty());
        assertTrue(auth.authenticate("A".repeat(43)).isEmpty());
    }

    private User promote(String email, Role role) {
        User u = auth.register("Staff " + role, email, PW, "8.8.8." + email.length(), "ua").user();
        store.update(u.withRole(role));
        return store.findById(u.id()).orElseThrow();
    }
}
