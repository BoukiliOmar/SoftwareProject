package com.yallahnsafro.provider;

/**
 * A provider could not answer. {@link #reason()} says why in a way the server can turn into a clear
 * message for the user (and the person running the server) without leaking raw provider responses.
 */
public class ProviderException extends Exception {
    /** Why a provider call failed. */
    public enum Reason {
        /** The API key/token was rejected (HTTP 401/403): wrong, expired, or a placeholder value. */
        KEY_REJECTED,
        /** Too many requests (HTTP 429): the free/sandbox quota is used up for now. */
        RATE_LIMITED,
        /** The provider took too long to answer. */
        TIMEOUT,
        /** The provider could not be reached (DNS, firewall, no internet). */
        UNREACHABLE,
        /** The provider rejected the search itself (HTTP 400/422), e.g. an unknown airport. */
        BAD_REQUEST,
        /** The provider answered, but with nothing usable for this search. */
        NO_RESULTS,
        /** Anything else (HTTP 5xx, unreadable answer…). */
        OTHER
    }

    private final Reason reason;

    public ProviderException(String message) { this(Reason.OTHER, message); }
    public ProviderException(String message, Throwable cause) { this(Reason.OTHER, message, cause); }
    public ProviderException(Reason reason, String message) { super(message); this.reason = reason; }
    public ProviderException(Reason reason, String message, Throwable cause) { super(message, cause); this.reason = reason; }

    public Reason reason() { return reason; }

    /** Maps an HTTP status code from a provider to a reason. */
    public static Reason forStatus(int status) {
        if (status == 401 || status == 403) return Reason.KEY_REJECTED;
        if (status == 429) return Reason.RATE_LIMITED;
        if (status == 408 || status == 504) return Reason.TIMEOUT;
        if (status == 400 || status == 404 || status == 422) return Reason.BAD_REQUEST;
        return Reason.OTHER;
    }
}
