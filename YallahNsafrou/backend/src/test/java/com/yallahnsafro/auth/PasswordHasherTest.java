package com.yallahnsafro.auth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {
    @Test void hashesAreSaltedAndVerify() {
        PasswordHasher h = new PasswordHasher(1_000);
        String a = h.hash("a long travel sentence"), b = h.hash("a long travel sentence");
        assertNotEquals(a, b);
        assertTrue(h.verify("a long travel sentence", a));
        assertFalse(h.verify("a long travel sentencE", a));
        assertFalse(h.verify("x", "garbage"));
        assertFalse(h.verify("x", "pbkdf2-sha256$abc$!!$!!"));
    }

    @Test void productionCostIsOwaspLevelAndOldHashesGetUpgraded() {
        assertEquals(600_000, PasswordHasher.DEFAULT_ITERATIONS);
        PasswordHasher weak = new PasswordHasher(1_000), strong = new PasswordHasher(2_000);
        String old = weak.hash("a long travel sentence");
        assertTrue(strong.needsRehash(old));
        assertTrue(strong.verify("a long travel sentence", old)); // old hashes still work
        assertFalse(strong.needsRehash(strong.hash("x")));
    }
}
