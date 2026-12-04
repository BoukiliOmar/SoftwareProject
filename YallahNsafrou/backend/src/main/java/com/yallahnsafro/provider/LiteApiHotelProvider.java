package com.yallahnsafro.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.model.PriceInfo;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.PricingUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Live hotel rates from LiteAPI (Nuitee). Free sandbox key, no credit card needed.
 * <ol>
 *   <li>GET  https://api.liteapi.travel/v3.0/data/hotels?countryCode=FR&amp;cityName=Paris&amp;limit=N → hotel ids + names</li>
 *   <li>POST https://api.liteapi.travel/v3.0/hotels/rates with those hotelIds → prices</li>
 * </ol>
 * Auth header: {@code X-API-Key}.
 */
public class LiteApiHotelProvider implements HotelProvider {
    public static final String BASE_URL = "https://api.liteapi.travel/v3.0";
    static final int HOTELS_TO_PRICE = 20;
    static final int MAX_RESULTS = 8;
    /** Search radius around the destination centre when the city name is unknown to LiteAPI (metres, min 1000). */
    static final int RADIUS_METERS = 15_000;

    private final String apiKey;
    private final HttpTransport http;
    private final Clock clock;
    private final ObjectMapper json = new ObjectMapper();

    private record HotelInfo(String id, String name, String address, Float stars) {}

    public LiteApiHotelProvider(String apiKey, HttpTransport http, Clock clock) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalArgumentException("LiteAPI key is required");
        this.apiKey = apiKey;
        this.http = http;
        this.clock = clock;
    }

    @Override public String name() { return "LiteAPI"; }

    @Override
    public List<HotelOption> searchHotels(SearchCriteria c) throws ProviderException {
        String city = cityName(c.destinationCity());
        Map<String, HotelInfo> hotels = parseHotelList(http.get(BASE_URL + "/data/hotels?countryCode=" + c.destinationCountry()
                + "&cityName=" + URLEncoder.encode(city, StandardCharsets.UTF_8) + "&limit=" + HOTELS_TO_PRICE, headers()));
        if (hotels.isEmpty() && c.hasCoordinates()) {
            // Destinations such as "Bali" or "Santorini" are regions/islands, not LiteAPI city names:
            // search around the destination centre instead.
            hotels = parseHotelList(http.get(BASE_URL + "/data/hotels?latitude=" + c.latitude() + "&longitude=" + c.longitude()
                    + "&radius=" + RADIUS_METERS + "&limit=" + HOTELS_TO_PRICE, headers()));
        }
        if (hotels.isEmpty()) throw new ProviderException(ProviderException.Reason.NO_RESULTS, "LiteAPI has no hotels for " + city);
        List<HotelOption> result = parseRates(http.postJson(BASE_URL + "/hotels/rates", headers(), ratesBody(c, hotels.keySet())), hotels, c);
        if (result.isEmpty()) throw new ProviderException(ProviderException.Reason.NO_RESULTS,
                "LiteAPI returned no available rates for " + city + " on these dates");
        return result;
    }

    /** GET /data/currencies — small static list that fails with 401 for a bad key. */
    @Override
    public void checkKey() throws ProviderException {
        http.get(BASE_URL + "/data/currencies", headers());
    }

    private Map<String, String> headers() { return Map.of("X-API-Key", apiKey); }

    /** "Malé (Maldives)" → "Malé": display labels in brackets are not part of the city name. */
    static String cityName(String display) {
        String s = display.replaceAll("\\s*\\([^)]*\\)", "").trim();
        return s.isEmpty() ? display.trim() : s;
    }

    Map<String, HotelInfo> parseHotelList(String body) throws ProviderException {
        Map<String, HotelInfo> hotels = new LinkedHashMap<>();
        for (JsonNode h : read(body).path("data")) {
            String id = h.path("id").asText("");
            if (id.isEmpty()) continue;
            Float stars = h.hasNonNull("stars") ? (float) h.path("stars").asDouble() : null;
            hotels.put(id, new HotelInfo(id, h.path("name").asText("Hotel"), h.path("address").asText(""), stars));
        }
        return hotels;
    }

    String ratesBody(SearchCriteria c, Iterable<String> hotelIds) {
        ObjectNode root = json.createObjectNode();
        ArrayNode ids = root.putArray("hotelIds");
        hotelIds.forEach(ids::add);
        root.put("checkin", c.startDate().toString());
        root.put("checkout", c.endDate().toString());
        root.put("currency", c.currency());
        root.put("guestNationality", c.guestNationality());
        ArrayNode occupancies = root.putArray("occupancies");
        int left = c.travelers();
        for (int room = 0; room < c.rooms(); room++) {
            int adults = Math.min(2, left);
            occupancies.addObject().put("adults", adults);
            left -= adults;
        }
        return root.toString();
    }

    List<HotelOption> parseRates(String body, Map<String, HotelInfo> hotels, SearchCriteria c) throws ProviderException {
        LocalDateTime now = LocalDateTime.now(clock);
        Map<String, HotelOption> cheapestPerHotel = new HashMap<>();
        for (JsonNode h : read(body).path("data")) {
            HotelInfo info = hotels.get(h.path("hotelId").asText());
            if (info == null) continue;
            for (JsonNode roomType : h.path("roomTypes")) {
                Money total = roomTypeTotal(roomType);
                if (total == null) continue;
                BigDecimal perNight = total.amount.divide(BigDecimal.valueOf(c.nights()), 2, RoundingMode.HALF_UP);
                HotelOption current = cheapestPerHotel.get(info.id());
                if (current != null && current.getPrice().getAmount().compareTo(perNight) <= 0) continue;
                PriceInfo price = PriceInfo.builder(perNight, total.currency, PriceProvenance.LIVE)
                        .unit(PricingUnit.PER_NIGHT).retrievedAt(now).provider(name()).build();
                HotelOption hotel = new HotelOption(info.id(), info.name(), info.address().isBlank() ? c.destinationCity() : info.address(), price);
                hotel.setStay(c.startDate(), c.endDate().isAfter(c.startDate()) ? c.endDate() : c.startDate().plusDays(1));
                if (info.stars() != null && info.stars() >= 0 && info.stars() <= 5) hotel.setStarRating(info.stars());
                hotel.setProviderLink(ProviderLinks.hotelSearch(info.name(), c));
                cheapestPerHotel.put(info.id(), hotel);
            }
        }
        List<HotelOption> result = new ArrayList<>(cheapestPerHotel.values());
        result.sort(Comparator.comparing(o -> o.getPrice().getAmount()));
        return result.size() > MAX_RESULTS ? new ArrayList<>(result.subList(0, MAX_RESULTS)) : result;
    }

    private record Money(BigDecimal amount, String currency) {}

    /** Uses roomType.offerRetailRate when present, else the sum of the room rates' retailRate.total[0]. */
    private static Money roomTypeTotal(JsonNode roomType) {
        JsonNode offer = roomType.path("offerRetailRate");
        if (offer.hasNonNull("amount")) return new Money(new BigDecimal(offer.path("amount").asText()), offer.path("currency").asText());
        BigDecimal sum = BigDecimal.ZERO;
        String currency = null;
        for (JsonNode rate : roomType.path("rates")) {
            JsonNode total = rate.path("retailRate").path("total").path(0);
            if (!total.hasNonNull("amount")) return null;
            sum = sum.add(new BigDecimal(total.path("amount").asText()));
            currency = total.path("currency").asText();
        }
        return currency == null ? null : new Money(sum, currency);
    }

    private JsonNode read(String body) throws ProviderException {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new ProviderException("Unreadable LiteAPI response", e);
        }
    }
}
