package com.yallahnsafro.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yallahnsafro.model.FlightOption;
import com.yallahnsafro.model.PriceInfo;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.PricingUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Live flight offers from the Duffel API (replacement for the shut-down Amadeus Self-Service API).
 * <p>
 * POST https://api.duffel.com/air/offer_requests?return_offers=true with headers
 * {@code Authorization: Bearer <token>}, {@code Duffel-Version: v2}, {@code Accept-Encoding: gzip}.
 * Test tokens start with {@code duffel_test_} and return test airline data for free.
 */
public class DuffelFlightProvider implements FlightProvider {
    public static final String BASE_URL = "https://api.duffel.com";
    static final int MAX_OFFERS = 10;
    /**
     * How long Duffel waits for the airlines, in ms (Duffel accepts 2 000–60 000, default 20 000).
     * Our HTTP timeout ({@link com.yallahnsafro.app.ProviderConfig#HTTP_TIMEOUT}) is longer, so Duffel
     * returns the offers it has instead of us hanging up first.
     */
    static final int SUPPLIER_TIMEOUT_MS = 20_000;

    private final String accessToken;
    private final HttpTransport http;
    private final Clock clock;
    private final ObjectMapper json = new ObjectMapper();

    public DuffelFlightProvider(String accessToken, HttpTransport http, Clock clock) {
        if (accessToken == null || accessToken.isBlank()) throw new IllegalArgumentException("Duffel access token is required");
        this.accessToken = accessToken;
        this.http = http;
        this.clock = clock;
    }

    @Override public String name() { return "Duffel"; }

    public boolean isTestMode() { return accessToken.startsWith("duffel_test_"); }

    @Override
    public List<FlightOption> searchFlights(SearchCriteria c) throws ProviderException {
        if (!c.hasAirports()) throw new IllegalArgumentException("Flights need both an origin and a destination airport code");
        String response = http.postJson(BASE_URL + "/air/offer_requests?return_offers=true&supplier_timeout=" + SUPPLIER_TIMEOUT_MS,
                headers(), requestBody(c));
        List<FlightOption> flights = parseOffers(response, c);
        if (flights.isEmpty()) throw new ProviderException(ProviderException.Reason.NO_RESULTS,
                "Duffel returned no offers for " + c.originAirport() + "-" + c.destinationAirport());
        return flights;
    }

    /** GET /air/airlines?limit=1 — free, tiny, and fails with 401 for a bad token. */
    @Override
    public void checkKey() throws ProviderException {
        http.get(BASE_URL + "/air/airlines?limit=1", headers());
    }

    private Map<String, String> headers() {
        return Map.of("Authorization", "Bearer " + accessToken, "Duffel-Version", "v2", "Accept-Encoding", "gzip");
    }

    String requestBody(SearchCriteria c) {
        ObjectNode data = json.createObjectNode();
        ArrayNode slices = data.putArray("slices");
        slices.addObject().put("origin", c.originAirport()).put("destination", c.destinationAirport())
                .put("departure_date", c.startDate().toString());
        slices.addObject().put("origin", c.destinationAirport()).put("destination", c.originAirport())
                .put("departure_date", c.endDate().toString());
        ArrayNode passengers = data.putArray("passengers");
        for (int i = 0; i < c.travelers(); i++) passengers.addObject().put("type", "adult");
        data.put("cabin_class", "economy");
        data.put("max_connections", 1);
        ObjectNode root = json.createObjectNode();
        root.set("data", data);
        return root.toString();
    }

    List<FlightOption> parseOffers(String body, SearchCriteria c) throws ProviderException {
        JsonNode offers;
        try {
            offers = json.readTree(body).path("data").path("offers");
        } catch (Exception e) {
            throw new ProviderException("Unreadable Duffel response", e);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        List<FlightOption> result = new ArrayList<>();
        for (JsonNode offer : offers) {
            try {
                result.add(toFlight(offer, c, now));
            } catch (RuntimeException skipped) {
                // One malformed offer must not hide the others.
            }
        }
        result.sort(Comparator.comparing(f -> f.getPrice().getAmount()));
        return result.size() > MAX_OFFERS ? new ArrayList<>(result.subList(0, MAX_OFFERS)) : result;
    }

    private FlightOption toFlight(JsonNode offer, SearchCriteria c, LocalDateTime now) {
        BigDecimal total = new BigDecimal(offer.path("total_amount").asText());
        BigDecimal perPerson = total.divide(BigDecimal.valueOf(c.travelers()), 2, RoundingMode.HALF_UP);
        PriceInfo price = PriceInfo.builder(perPerson, offer.path("total_currency").asText(), PriceProvenance.LIVE)
                .unit(PricingUnit.PER_PERSON).retrievedAt(now).provider(name()).build();

        String airline = offer.path("owner").path("name").asText("Airline");
        JsonNode outbound = offer.path("slices").path(0).path("segments");
        JsonNode first = outbound.path(0), last = outbound.path(outbound.size() - 1);

        FlightOption flight = new FlightOption(offer.path("id").asText(), airline + " " + c.originAirport() + "-" + c.destinationAirport(),
                first.path("origin").path("iata_code").asText(c.originAirport()),
                last.path("destination").path("iata_code").asText(c.destinationAirport()), price);
        flight.setFlightDetails(airline,
                first.path("marketing_carrier").path("iata_code").asText("") + first.path("marketing_carrier_flight_number").asText(""),
                LocalDateTime.parse(first.path("departing_at").asText()), LocalDateTime.parse(last.path("arriving_at").asText()));
        flight.setStops(Math.max(0, outbound.size() - 1));

        JsonNode inbound = offer.path("slices").path(1).path("segments");
        if (inbound.size() > 0) {
            flight.setReturnDetails(LocalDateTime.parse(inbound.path(0).path("departing_at").asText()),
                    LocalDateTime.parse(inbound.path(inbound.size() - 1).path("arriving_at").asText()));
        }
        flight.setProviderLink(ProviderLinks.flightSearch(c));
        return flight;
    }
}
