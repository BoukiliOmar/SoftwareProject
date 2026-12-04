package com.yallahnsafro.app;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yallahnsafro.TestData;
import com.yallahnsafro.auth.AuthService;
import com.yallahnsafro.auth.InMemoryAuthStore;
import com.yallahnsafro.auth.PasswordHasher;
import com.yallahnsafro.cache.InMemoryProviderCache;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.provider.FlightProvider;
import com.yallahnsafro.provider.HotelProvider;
import com.yallahnsafro.provider.ProviderException;
import com.yallahnsafro.provider.SearchCriteria;
import com.yallahnsafro.web.WebSecurity;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** /api/flights, /api/hotels and /api/health explain WHY live prices are missing. */
class LiveSearchServerTest {
    private final Clock clock = Clock.systemUTC();

    private ServerApp app(FlightProvider f, HotelProvider h) {
        InMemoryAuthStore store = new InMemoryAuthStore();
        AuthService auth = new AuthService(store, store, store, new PasswordHasher(1_000), clock);
        return new ServerApp(Path.of("."), f, h, auth, new WebSecurity(new WebSecurity.Config(true, false, null)),
                new InMemoryProviderCache(), clock);
    }

    private static Map<String, String> flightQuery() {
        return new HashMap<>(Map.of("origin", "CMN", "destination", "CDG", "departureDate", "2027-04-10",
                "returnDate", "2027-04-13", "destCity", "Paris", "destCountry", "FR"));
    }

    private static FlightProvider failingFlights(ProviderException.Reason reason) {
        return new FlightProvider() {
            public String name() { return "Duffel"; }
            public List<com.yallahnsafro.model.FlightOption> searchFlights(SearchCriteria c) throws ProviderException {
                throw new ProviderException(reason, "HTTP 401 from api.duffel.com: {\"errors\":[{\"title\":\"secret\"}]}");
            }
            public void checkKey() throws ProviderException { throw new ProviderException(reason, "HTTP 401 from api.duffel.com"); }
        };
    }

    @Test void placeholderKeysCountAsNotConfigured() {
        assertTrue(ProviderConfig.isPlaceholder("duffel_test_put_your_token_here"));
        assertTrue(ProviderConfig.isPlaceholder("put_your_liteapi_sandbox_key_here"));
        assertTrue(ProviderConfig.isPlaceholder("  "));
        assertTrue(ProviderConfig.isPlaceholder("<your key>"));
        assertFalse(ProviderConfig.isPlaceholder("duffel_test_Ab12Cd34Ef56"));
        assertFalse(ProviderConfig.isPlaceholder("sand_1b2c3d4e-5f60-7182-93a4-b5c6d7e8f901"));

        Map<String, String> env = Map.of(ProviderConfig.DUFFEL_ENV, "duffel_test_put_your_token_here",
                ProviderConfig.LITEAPI_ENV, "put_your_liteapi_sandbox_key_here");
        assertNull(ProviderConfig.flightProvider(env, null, clock));
        assertNull(ProviderConfig.hotelProvider(env, null, clock));
        assertTrue(ProviderConfig.keyStatus(env, ProviderConfig.DUFFEL_ENV).contains("placeholder"));
    }

    @Test void notConfiguredSaysSo() {
        ObjectNode n = app(null, null).flights(flightQuery(), null);
        assertFalse(n.path("live").asBoolean());
        assertEquals("NOT_CONFIGURED", n.path("reason").asText());
    }

    @Test void rejectedKeyIsExplainedWithoutLeakingProviderTextInProduction() {
        ServerApp app = app(failingFlights(ProviderException.Reason.KEY_REJECTED), null);
        ObjectNode n = app.flights(flightQuery(), null);
        assertEquals("KEY_REJECTED", n.path("reason").asText());
        assertTrue(n.path("error").asText().contains("rejected"));
        assertFalse(n.has("detail"), "raw provider text only in development or for admins");
        assertFalse(app.flightsUsable(), "after a rejected key, health stops advertising live flights");
    }

    @Test void developmentShowsTheProviderDetail() {
        ServerApp app = app(failingFlights(ProviderException.Reason.TIMEOUT), null);
        app.setExposeDetails(true);
        ObjectNode n = app.flights(flightQuery(), null);
        assertEquals("TIMEOUT", n.path("reason").asText());
        assertTrue(n.path("detail").asText().contains("api.duffel.com"));
        assertTrue(app.flightsUsable(), "a timeout does not switch live flights off");
    }

    @Test void startupKeyCheckTurnsOffARejectedProvider() {
        ServerApp app = app(failingFlights(ProviderException.Reason.KEY_REJECTED), null);
        assertTrue(app.flightsUsable());
        app.checkProviderKeys();
        assertFalse(app.flightsUsable());
    }

    @Test void startupKeyCheckKeepsProviderWhenOnlyUnreachable() {
        ServerApp app = app(failingFlights(ProviderException.Reason.UNREACHABLE), null);
        app.checkProviderKeys();
        assertTrue(app.flightsUsable());
    }

    @Test void hotelSearchWorksWithoutOriginAndPassesCoordinates() {
        List<SearchCriteria> seen = new ArrayList<>();
        HotelProvider hotels = new HotelProvider() {
            public String name() { return "LiteAPI"; }
            public List<HotelOption> searchHotels(SearchCriteria c) { seen.add(c); return List.of(); }
        };
        Map<String, String> q = new HashMap<>(Map.of("city", "Bali", "countryCode", "ID", "checkIn", "2027-04-10",
                "checkOut", "2027-04-13", "lat", "-8.7", "lng", "115.17"));
        ObjectNode n = app(null, hotels).hotels(q, null);
        assertEquals(1, seen.size(), "the search reached the provider: " + n);
        assertEquals("", seen.get(0).originAirport());
        assertEquals(-8.7, seen.get(0).latitude());
        assertEquals("NO_RESULTS", n.path("reason").asText());
    }

    @Test void badDatesAreABadRequestNotAServerError() {
        Map<String, String> q = flightQuery();
        q.put("departureDate", "10/04/2027");
        ObjectNode n = app(failingFlights(ProviderException.Reason.OTHER), null).flights(q, null);
        assertEquals("BAD_REQUEST", n.path("reason").asText());
    }
}
