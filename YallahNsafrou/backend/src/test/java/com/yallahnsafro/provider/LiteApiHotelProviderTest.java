package com.yallahnsafro.provider;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yallahnsafro.TestData;
import com.yallahnsafro.TestData.FakeHttp;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.PricingUnit;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

class LiteApiHotelProviderTest {
    private static String respond(String url) {
        if (url.contains("/data/hotels")) return TestData.fixture("liteapi-hotels.json");
        if (url.endsWith("/hotels/rates")) return TestData.fixture("liteapi-rates.json");
        return null;
    }

    @Test
    void looksUpHotelsThenRates() throws Exception {
        FakeHttp http = new FakeHttp(LiteApiHotelProviderTest::respond);
        new LiteApiHotelProvider("sand_key", http, Clock.systemUTC()).searchHotels(TestData.criteria(3, "EUR"));

        assertEquals(2, http.requests.size());
        FakeHttp.Request list = http.requests.get(0);
        assertEquals("GET", list.method());
        assertTrue(list.url().startsWith("https://api.liteapi.travel/v3.0/data/hotels?countryCode=FR&cityName=Paris"));
        assertEquals("sand_key", list.headers().get("X-API-Key"));

        JsonNode body = new ObjectMapper().readTree(http.requests.get(1).body());
        assertEquals(3, body.path("hotelIds").size());
        assertEquals("2027-04-10", body.path("checkin").asText());
        assertEquals("2027-04-13", body.path("checkout").asText());
        assertEquals("EUR", body.path("currency").asText());
        assertEquals("MA", body.path("guestNationality").asText());
        assertEquals(2, body.path("occupancies").size(), "3 travelers need 2 rooms");
        assertEquals(2, body.path("occupancies").path(0).path("adults").asInt());
        assertEquals(1, body.path("occupancies").path(1).path("adults").asInt());
    }

    @Test
    void keepsCheapestRoomPerHotelAsLivePricePerNight() throws Exception {
        List<HotelOption> hotels = new LiteApiHotelProvider("sand_key", new FakeHttp(LiteApiHotelProviderTest::respond), Clock.systemUTC())
                .searchHotels(TestData.criteria(2, "EUR"));

        assertEquals(2, hotels.size(), "hotel without rates and unknown hotel ids are ignored");
        HotelOption first = hotels.get(0);
        assertEquals("Hotel Lumiere", first.getName());
        assertEquals(new BigDecimal("100.00"), first.getPrice().getAmount(), "cheapest room: 300 EUR / 3 nights");
        assertEquals(PricingUnit.PER_NIGHT, first.getPrice().getUnit());
        assertEquals(PriceProvenance.LIVE, first.getPrice().getProvenance());
        assertEquals("LiteAPI", first.getPrice().getProvider());
        assertEquals(3, first.numberOfNights());
        assertEquals(3f, first.getStarRating());
        assertTrue(first.getProviderLink().startsWith("https://www.booking.com/"));

        assertEquals("Grand Hotel Test", hotels.get(1).getName());
        assertEquals(new BigDecimal("300.00"), hotels.get(1).getPrice().getAmount());
    }

    @Test
    void errorsWhenCityHasNoHotels() {
        FakeHttp http = new FakeHttp(url -> "{\"data\":[]}");
        LiteApiHotelProvider p = new LiteApiHotelProvider("sand_key", http, Clock.systemUTC());
        assertThrows(ProviderException.class, () -> p.searchHotels(TestData.criteria(1, "EUR")));
    }
}
