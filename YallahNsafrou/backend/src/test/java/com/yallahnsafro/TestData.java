package com.yallahnsafro;

import com.yallahnsafro.model.TravelPreferences;
import com.yallahnsafro.model.TripPlan;
import com.yallahnsafro.provider.HttpTransport;
import com.yallahnsafro.provider.ProviderException;
import com.yallahnsafro.provider.SearchCriteria;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class TestData {
    public static final LocalDate START = LocalDate.of(2027, 4, 10);

    private TestData() {}

    public static TripPlan trip(int days, int travelers, String... interests) {
        TravelPreferences prefs = new TravelPreferences(new BigDecimal("20000"), "MAD");
        for (String i : interests) prefs.addInterest(i);
        return TripPlan.ofDuration("T1", "Paris", "Rabat", START, days, travelers, prefs);
    }

    public static SearchCriteria criteria(int travelers, String currency) {
        return new SearchCriteria("RBA", "CDG", "Paris", "FR", START, START.plusDays(3), travelers, currency, "MA");
    }

    public static String fixture(String name) {
        try (InputStream in = TestData.class.getResourceAsStream("/fixtures/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Records requests and answers with canned bodies chosen by URL. */
    public static final class FakeHttp implements HttpTransport {
        public record Request(String method, String url, Map<String, String> headers, String body) {}
        public final List<Request> requests = new ArrayList<>();
        private final Function<String, String> responder;

        public FakeHttp(Function<String, String> responder) { this.responder = responder; }

        @Override public String get(String url, Map<String, String> headers) throws ProviderException {
            requests.add(new Request("GET", url, headers, null));
            return answer(url);
        }
        @Override public String postJson(String url, Map<String, String> headers, String body) throws ProviderException {
            requests.add(new Request("POST", url, headers, body));
            return answer(url);
        }
        private String answer(String url) throws ProviderException {
            String body = responder.apply(url);
            if (body == null) throw new ProviderException("HTTP 503 (fake)");
            return body;
        }
    }
}
