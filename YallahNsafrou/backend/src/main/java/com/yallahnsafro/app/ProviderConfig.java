package com.yallahnsafro.app;

import com.yallahnsafro.provider.DuffelFlightProvider;
import com.yallahnsafro.provider.FlightProvider;
import com.yallahnsafro.provider.HotelProvider;
import com.yallahnsafro.provider.HttpTransport;
import com.yallahnsafro.provider.JdkHttpTransport;
import com.yallahnsafro.provider.LiteApiHotelProvider;
import com.yallahnsafro.provider.SampleDataProvider;
import com.yallahnsafro.service.CurrencyConverter;
import com.yallahnsafro.service.SearchEngine;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;

/**
 * Builds the search engine from environment variables. Keys stay on the server (NFR4).
 * <ul>
 *   <li>{@code DUFFEL_ACCESS_TOKEN} – flights (test tokens start with duffel_test_)</li>
 *   <li>{@code LITEAPI_API_KEY} – hotels (sandbox keys are free)</li>
 * </ul>
 * A missing variable — or one still holding the placeholder text from .env.example — simply means
 * that category uses labeled sample data.
 */
public final class ProviderConfig {
    public static final String DUFFEL_ENV = "DUFFEL_ACCESS_TOKEN";
    public static final String LITEAPI_ENV = "LITEAPI_API_KEY";

    /**
     * Timeout for each call to Duffel / LiteAPI. Live Duffel searches wait up to 20 s for the airlines
     * (see DuffelFlightProvider.SUPPLIER_TIMEOUT_MS), and LiteAPI prices up to 20 hotels per call,
     * so 12 s was too short. js/api.js waits a little longer than two calls in a row.
     */
    public static final Duration HTTP_TIMEOUT = Duration.ofSeconds(35);

    private ProviderConfig() {}

    /** A ready-made HTTP transport with {@link #HTTP_TIMEOUT}. */
    public static HttpTransport httpTransport() { return new JdkHttpTransport(HTTP_TIMEOUT); }

    /**
     * True for an empty value or one that is obviously not a real key: the placeholders from
     * .env.example ("duffel_test_put_your_token_here", "put_your_liteapi_sandbox_key_here"), "&lt;token&gt;",
     * "changeme", "xxx", or a bare "duffel_test_" prefix.
     */
    public static boolean isPlaceholder(String value) {
        if (value == null || value.isBlank()) return true;
        String v = value.trim().toLowerCase(java.util.Locale.ROOT);
        return v.contains("put_your") || v.contains("your_token") || v.contains("your_key") || v.contains("your-key")
                || v.endsWith("_here") || v.contains("<") || v.contains("changeme") || v.matches("x{3,}")
                || v.equals("duffel_test_") || v.equals("duffel_live_");
    }

    /** One line for the startup log explaining whether a key will be used. */
    static String keyStatus(Map<String, String> env, String name) {
        String v = env.get(name);
        if (v == null || v.isBlank()) return "demo — " + name + " is empty (see backend/.env.example)";
        if (isPlaceholder(v)) return "demo — " + name + " still has the placeholder text from .env.example; paste your real key in backend/.env";
        return "key found — checking it with the provider…";
    }

    public static SearchEngine searchEngine(Map<String, String> env, CurrencyConverter converter) {
        HttpTransport http = httpTransport();
        Clock clock = Clock.systemDefaultZone();
        // Restaurants and activities: Google Places API (New) is the planned live source.
        return new SearchEngine(flightProvider(env, http, clock), hotelProvider(env, http, clock), null, new SampleDataProvider(converter));
    }

    /** Flights provider, or null when DUFFEL_ACCESS_TOKEN is not set or is a placeholder (demo mode for flights). */
    public static FlightProvider flightProvider(Map<String, String> env, HttpTransport http, Clock clock) {
        String key = env.get(DUFFEL_ENV);
        return isPlaceholder(key) ? null : new DuffelFlightProvider(key.trim(), http, clock);
    }

    /** Hotels provider, or null when LITEAPI_API_KEY is not set or is a placeholder (demo mode for hotels). */
    public static HotelProvider hotelProvider(Map<String, String> env, HttpTransport http, Clock clock) {
        String key = env.get(LITEAPI_ENV);
        return isPlaceholder(key) ? null : new LiteApiHotelProvider(key.trim(), http, clock);
    }
}
