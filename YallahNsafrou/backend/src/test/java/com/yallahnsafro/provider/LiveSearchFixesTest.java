package com.yallahnsafro.provider;

import static org.junit.jupiter.api.Assertions.*;

import com.yallahnsafro.TestData;
import com.yallahnsafro.TestData.FakeHttp;
import com.yallahnsafro.model.HotelOption;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Regression tests for the reasons live search silently fell back to demo data. */
class LiveSearchFixesTest {

    @Test void hotelSearchNeedsNoAirportCodes() {
        SearchCriteria c = new SearchCriteria("", null, "Paris", "FR", TestData.START, TestData.START.plusDays(2), 1, "USD", "FR");
        assertEquals("", c.originAirport());
        assertFalse(c.hasAirports());
    }

    @Test void givenAirportCodesMustStillBeValid() {
        assertThrows(IllegalArgumentException.class,
                () -> new SearchCriteria("Rabat", "CDG", "Paris", "FR", TestData.START, TestData.START, 1, "USD", "MA"));
        assertEquals("RBA", new SearchCriteria(" rba ", "cdg", "Paris", "FR", TestData.START, TestData.START, 1, "USD", "MA").originAirport());
    }

    @Test void coordinatesComeInPairsAndInRange() {
        assertThrows(IllegalArgumentException.class,
                () -> new SearchCriteria("", "", "Bali", "ID", TestData.START, TestData.START, 1, "USD", "ID", -8.7, null));
        assertThrows(IllegalArgumentException.class,
                () -> new SearchCriteria("", "", "Bali", "ID", TestData.START, TestData.START, 1, "USD", "ID", 95.0, 10.0));
    }

    @Test void flightSearchWithoutAirportsIsRefusedBeforeCallingDuffel() {
        FakeHttp http = new FakeHttp(url -> "{}");
        SearchCriteria c = new SearchCriteria("", "", "Paris", "FR", TestData.START, TestData.START.plusDays(2), 1, "USD", "FR");
        assertThrows(IllegalArgumentException.class, () -> new DuffelFlightProvider("duffel_test_x", http, Clock.systemUTC()).searchFlights(c));
        assertTrue(http.requests.isEmpty());
    }

    @Test void cityLabelInBracketsIsDroppedForLiteApi() {
        assertEquals("Malé", LiteApiHotelProvider.cityName("Malé (Maldives)"));
        assertEquals("Paris", LiteApiHotelProvider.cityName("Paris"));
    }

    @Test void liteApiFallsBackToCoordinatesWhenCityNameIsUnknown() throws Exception {
        FakeHttp http = new FakeHttp(url -> {
            if (url.contains("cityName=")) return "{\"data\":[]}";                     // "Bali" is not a city
            if (url.contains("latitude=")) return TestData.fixture("liteapi-hotels.json");
            if (url.endsWith("/hotels/rates")) return TestData.fixture("liteapi-rates.json");
            return null;
        });
        SearchCriteria bali = new SearchCriteria("", "DPS", "Bali", "ID", TestData.START, TestData.START.plusDays(3), 2, "EUR", "MA", -8.7, 115.17);
        List<HotelOption> hotels = new LiteApiHotelProvider("k", http, Clock.systemUTC()).searchHotels(bali);
        assertFalse(hotels.isEmpty());
        assertEquals(3, http.requests.size());
        assertTrue(http.requests.get(1).url().contains("latitude=-8.7&longitude=115.17&radius=15000"), http.requests.get(1).url());
    }

    @Test void noHotelsIsReportedAsNoResults() {
        FakeHttp http = new FakeHttp(url -> "{\"data\":[]}");
        ProviderException e = assertThrows(ProviderException.class,
                () -> new LiteApiHotelProvider("k", http, Clock.systemUTC()).searchHotels(TestData.criteria(1, "EUR")));
        assertEquals(ProviderException.Reason.NO_RESULTS, e.reason());
    }

    @Test void httpStatusesMapToReasons() {
        assertEquals(ProviderException.Reason.KEY_REJECTED, ProviderException.forStatus(401));
        assertEquals(ProviderException.Reason.KEY_REJECTED, ProviderException.forStatus(403));
        assertEquals(ProviderException.Reason.RATE_LIMITED, ProviderException.forStatus(429));
        assertEquals(ProviderException.Reason.BAD_REQUEST, ProviderException.forStatus(422));
        assertEquals(ProviderException.Reason.OTHER, ProviderException.forStatus(502));
    }

    @Test void keyChecksUseCheapEndpoints() throws Exception {
        FakeHttp http = new FakeHttp(url -> "{\"data\":[]}");
        new DuffelFlightProvider("duffel_test_x", http, Clock.systemUTC()).checkKey();
        new LiteApiHotelProvider("k", http, Clock.systemUTC()).checkKey();
        assertEquals("https://api.duffel.com/air/airlines?limit=1", http.requests.get(0).url());
        assertEquals("https://api.liteapi.travel/v3.0/data/currencies", http.requests.get(1).url());
        assertEquals(Map.of("X-API-Key", "k"), http.requests.get(1).headers());
    }
}
