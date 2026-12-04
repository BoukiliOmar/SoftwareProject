package com.yallahnsafro.service;

import static org.junit.jupiter.api.Assertions.*;

import com.yallahnsafro.TestData;
import com.yallahnsafro.TestData.FakeHttp;
import com.yallahnsafro.model.ItemCategory;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.TripPlan;
import com.yallahnsafro.provider.DuffelFlightProvider;
import com.yallahnsafro.provider.LiteApiHotelProvider;
import com.yallahnsafro.provider.SampleDataProvider;
import java.time.Clock;
import org.junit.jupiter.api.Test;

class SearchEngineTest {
    private final CurrencyConverter fx = new FixedRateCurrencyConverter();
    private final SampleDataProvider sample = new SampleDataProvider(fx);

    @Test
    void usesLiveProvidersWhenTheyAnswer() {
        FakeHttp http = new FakeHttp(url -> {
            if (url.contains("duffel")) return TestData.fixture("duffel-offers.json");
            if (url.contains("/data/hotels")) return TestData.fixture("liteapi-hotels.json");
            return TestData.fixture("liteapi-rates.json");
        });
        SearchEngine engine = new SearchEngine(new DuffelFlightProvider("duffel_test_x", http, Clock.systemUTC()),
                new LiteApiHotelProvider("k", http, Clock.systemUTC()), null, sample);

        SearchResult r = engine.search(TestData.criteria(2, "MAD"));
        assertEquals("Duffel", r.sources().get(ItemCategory.FLIGHT));
        assertEquals("LiteAPI", r.sources().get(ItemCategory.HOTEL));
        assertEquals("Sample data", r.sources().get(ItemCategory.ACTIVITY));
        assertTrue(r.warnings().isEmpty());
        assertEquals(PriceProvenance.LIVE, r.flights().get(0).getPrice().getProvenance());
    }

    @Test
    void fallsBackToLabeledSampleDataWhenProviderFails() {
        FakeHttp down = new FakeHttp(url -> null);   // every call fails
        SearchEngine engine = new SearchEngine(new DuffelFlightProvider("duffel_test_x", down, Clock.systemUTC()),
                new LiteApiHotelProvider("k", down, Clock.systemUTC()), null, sample);

        SearchResult r = engine.search(TestData.criteria(2, "MAD"));
        assertEquals("Sample data", r.sources().get(ItemCategory.FLIGHT));
        assertEquals("Sample data", r.sources().get(ItemCategory.HOTEL));
        assertEquals(2, r.warnings().size());
        assertTrue(r.warnings().get(0).startsWith("Duffel unavailable"));
        assertFalse(r.flights().isEmpty());
        assertTrue(r.flights().stream().allMatch(f -> f.getPrice().getProvenance() == PriceProvenance.SAMPLE));
    }

    /** Acceptance criteria 1 and 4: with providers disabled a full plan is produced and every price is labeled. */
    @Test
    void fullPlanWithoutAnyProviderAndEveryPriceLabeled() {
        SearchEngine engine = new SearchEngine(null, null, null, sample);
        TripPlan trip = TestData.trip(5, 2, "Culture");
        SearchResult options = engine.search(TestData.criteria(2, "MAD"));

        new ItineraryPlanner().generateItinerary(trip, options);
        var budget = new BudgetCalculator(fx).calculateBudget(trip);

        assertEquals(5, trip.getItinerary().getDays().size());
        assertTrue(trip.getItinerary().getDays().stream().allMatch(d -> !d.getItems().isEmpty()));
        assertTrue(trip.getItinerary().allItems().stream()
                .filter(i -> i.effectivePrice() != null)
                .allMatch(i -> i.effectivePrice().hasValidLabel()));
        assertTrue(budget.getTotalAmount().signum() > 0);
        assertTrue(budget.validateTotal());
    }
}
