package com.yallahnsafro.db;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class DatabaseTest {
    @Test void convertsNeonStyleUrl() {
        var j = Database.toJdbc("postgresql://app_user:p%40ss@ep-cool-1.eu-central-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require", null, null);
        assertEquals("jdbc:postgresql://ep-cool-1.eu-central-1.aws.neon.tech/neondb?sslmode=require", j.url());
        assertEquals("app_user", j.user());
        assertEquals("p@ss", j.password());
    }

    @Test void keepsJdbcUrlAndSeparateCredentials() {
        var j = Database.toJdbc("jdbc:postgresql://localhost:5432/yallah", "u", "p");
        assertEquals("jdbc:postgresql://localhost:5432/yallah", j.url());
        assertEquals("u", j.user());
    }

    @Test void portAndNoQuery() {
        assertEquals("jdbc:postgresql://db.example.com:6543/postgres",
                Database.toJdbc("postgres://u:p@db.example.com:6543/postgres", null, null).url());
    }

    @Test void rejectsOtherSchemes() {
        assertThrows(IllegalArgumentException.class, () -> Database.toJdbc("mysql://x/y", null, null));
    }

    @Test void schemaSplitsIntoStatements() throws Exception {
        String sql = new String(Database.class.getResourceAsStream("/db/schema.sql").readAllBytes());
        var stmts = Database.splitStatements(sql);
        assertEquals(8, stmts.size());
        assertTrue(stmts.stream().allMatch(s -> s.startsWith("CREATE")));
    }
}
