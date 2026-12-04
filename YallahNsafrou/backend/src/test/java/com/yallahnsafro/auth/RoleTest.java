package com.yallahnsafro.auth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RoleTest {
    @Test void leastPrivilege() {
        assertTrue(Role.TRAVELER.can(Permission.SEARCH_LIVE));
        assertFalse(Role.TRAVELER.can(Permission.USERS_READ));
        assertTrue(Role.SUPPORT.can(Permission.USERS_UNLOCK));
        assertFalse(Role.SUPPORT.can(Permission.ROLES_ASSIGN));
        assertFalse(Role.SUPPORT.can(Permission.USERS_MANAGE));
        for (Permission p : Permission.values()) assertTrue(Role.ADMIN.can(p));
    }

    @Test void parse() {
        assertEquals(Role.ADMIN, Role.parse(" admin "));
        assertNull(Role.parse("root"));
        assertNull(Role.parse(null));
    }
}
