package com.yallahnsafro.provider;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yallahnsafro.TestData;
import com.yallahnsafro.TestData.FakeHttp;
import com.yallahnsafro.model.FlightOption;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.PricingUnit;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class DuffelFlightProviderTest {
    private final Clock clock = Clock.fixed(Instant.parse("2027-01-05T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void sendsRoundTripOfferRequestWithRequiredHeaders() throws Exception {
        FakeHttp http = new FakeHttp(url -> TestData.fixture("duffel-offers.json"));
        new DuffelFlightProvider("duffel_test_abc", http, clock).searchFlights(TestData.criteria(2, "MAD"));

        FakeHttp.Request req = http.requests.get(0);
        assertEquals("POST", req.method());
        assertEquals("https://api.duffel.com/air/offer_requests?return_offers=true&supplier_timeout=20000", req.url());
        assertEquals("Bearer duffel_test_abc", req.headers().get("Authorization"));
        assertEquals("v2", req.headers().get("Duffel-Version"));
        assertEquals("gzip", req.headers().get("Accept-Encoding"));

        JsonNode data = new ObjectMapper().readTree(req.body()).path("data");
        assertEquals("RBA", data.path("slices").path(0).path("origin").asText());
        assertEquals("CDG", data.path("slices").path(0).path("destination").asText());
        assertEquals("2027-04-10", data.path("slices").path(0).path("departure_date").asText());
        assertEquals("CDG", data.path("slices").path(1).path("origin").asText());
        assertEquals("2027-04-13", data.path("slices").path(1).path("departure_date").asText());
        assertEquals(2, data.path("passengers").size());
        assertEquals("adult", data.path("passengers").path(0).path("type").asText());
    }

    @Test
    void parsesOffersCheapestFirstWithPerPersonLivePrices() throws Exception {
        FakeHttp http = new FakeHttp(url -> TestData.fixture("duffel-offers.json"));
        List<FlightOption> flights = new DuffelFlightProvider("duffel_test_abc", http, clock).searchFlights(TestData.criteria(2, "MAD"));

        assertEquals(2, flights.size(), "the malformed offer is skipped");
        FlightOption cheap = flights.get(0);
        assertEquals("off_cheap", cheap.getOptionId());
        assertEquals(new BigDecimal("205.00"), cheap.getPrice().getAmount(), "410.00 total / 2 travelers");
        assertEquals("EUR", cheap.getPrice().getCurrency());
        assertEquals(PricingUnit.PER_PERSON, cheap.getPrice().getUnit());
        assertEquals(PriceProvenance.LIVE, cheap.getPrice().getProvenance());
        assertEquals("Duffel", cheap.getPrice().getProvider());
        assertEquals(LocalDateTime.of(2027, 1, 5, 10, 0), cheap.getPrice().getRetrievedAt());
        assertEquals("Duffel Airways", cheap.getAirline());
        assertEquals("ZZ300", cheap.getFlightNumber());
        assertEquals(LocalDateTime.of(2027, 4, 10, 9, 15), cheap.getDepartureAt());
        assertTrue(cheap.isRoundTrip());
        assertEquals(LocalDateTime.of(2027, 4, 13, 15, 0), cheap.getReturnDepartureAt());
        assertNotNull(cheap.getProviderLink());

        FlightOption connecting = flights.get(1);
        assertEquals(1, connecting.getStops());
        assertEquals("CDG", connecting.getDestination());
        assertEquals(LocalDateTime.of(2027, 4, 10, 12, 5), connecting.getArrivalAt());
    }

    @Test
    void noOffersIsAProviderError() {
        FakeHttp http = new FakeHttp(url -> "{\"data\":{\"offers\":[]}}");
        DuffelFlightProvider p = new DuffelFlightProvider("duffel_test_abc", http, clock);
        assertThrows(ProviderException.class, () -> p.searchFlights(TestData.criteria(1, "MAD")));
    }

    @Test
    void detectsTestMode() {
        assertTrue(new DuffelFlightProvider("duffel_test_x", null, clock).isTestMode());
        assertFalse(new DuffelFlightProvider("duffel_live_x", null, clock).isTestMode());
    }
}
