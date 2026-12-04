package com.yallahnsafro.auth;

/** A refusal with an HTTP status and a message that is safe to show to the user. */
public class AuthException extends RuntimeException {
    private final int status;

    public AuthException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() { return status; }

    public static AuthException badRequest(String m) { return new AuthException(400, m); }
    public static AuthException unauthorized(String m) { return new AuthException(401, m); }
    public static AuthException forbidden() { return new AuthException(403, "You don't have permission to do that."); }
    public static AuthException tooMany() { return new AuthException(429, "Too many attempts. Please wait a few minutes and try again."); }
}
