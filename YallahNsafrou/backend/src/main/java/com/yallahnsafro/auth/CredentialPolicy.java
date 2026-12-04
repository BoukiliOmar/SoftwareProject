package com.yallahnsafro.auth;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Input rules for e-mails, names and passwords. Messages are shown to the user as-is. */
public final class CredentialPolicy {
    public static final int MIN_PASSWORD = 12, MAX_PASSWORD = 128;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]{1,64}@[^\\s@]+\\.[^\\s@]{2,}$");
    /** A small block-list of the passwords attackers try first. */
    private static final Set<String> COMMON = Set.of(
            "123456789012", "1234567890123", "password1234", "password12345", "passwordpassword",
            "qwertyuiop12", "qwertyuiop123", "azertyuiop12", "111111111111", "000000000000",
            "iloveyou1234", "welcome12345", "letmein12345", "admin1234567", "administrator",
            "motdepasse123", "yallahnsafro", "yallahnsafro1", "yallahnsafro123", "abcdefghijkl");

    private CredentialPolicy() {}

    public static String normalizeEmail(String email) {
        String e = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (e.length() > 254 || !EMAIL.matcher(e).matches()) throw AuthException.badRequest("Please enter a valid email address.");
        return e;
    }

    public static String normalizeName(String name) {
        String n = name == null ? "" : name.replaceAll("\\p{Cntrl}", "").trim().replaceAll("\\s+", " ");
        if (n.length() < 2) throw AuthException.badRequest("Please enter your name.");
        if (n.length() > 100) throw AuthException.badRequest("Name is too long (100 characters max).");
        return n;
    }

    public static void checkPassword(String password, String email) {
        if (password == null || password.length() < MIN_PASSWORD)
            throw AuthException.badRequest("Password must be at least " + MIN_PASSWORD + " characters.");
        if (password.length() > MAX_PASSWORD)
            throw AuthException.badRequest("Password is too long (" + MAX_PASSWORD + " characters max).");
        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower)) throw AuthException.badRequest("This password is too common. Please choose another.");
        if (password.chars().distinct().count() < 5) throw AuthException.badRequest("Password is too repetitive. Please choose another.");
        if (email != null) {
            String local = email.contains("@") ? email.substring(0, email.indexOf('@')).toLowerCase(Locale.ROOT) : "";
            if (local.length() >= 4 && lower.contains(local))
                throw AuthException.badRequest("Password must not contain your email address.");
        }
    }
}
