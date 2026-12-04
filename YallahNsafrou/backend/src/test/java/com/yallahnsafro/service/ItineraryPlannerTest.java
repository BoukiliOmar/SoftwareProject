package com.yallahnsafro.service;

import static org.junit.jupiter.api.Assertions.*;

import com.yallahnsafro.TestData;
import com.yallahnsafro.model.*;
import com.yallahnsafro.provider.SampleDataProvider;
import java.util.List;
import org.junit.jupiter.api.Test;

class ItineraryPlannerTest {
    private final SampleDataProvider sample = new SampleDataProvider(new FixedRateCurrencyConverter());
    private final SearchEngine engine = new SearchEngine(null, null, null, sample);
    private final ItineraryPlanner planner = new ItineraryPlanner();

    private static List<String> titles(ItineraryDay d) { return d.getItems().stream().map(ItineraryItem::getTitle).toList(); }

    @Test
    void firstDayHasFlightAndHotelLastDayHasReturnFlight() {
        TripPlan trip = TestData.trip(4, 2);
        Itinerary it = planner.generateItinerary(trip, engine.search(TestData.criteria(2, "MAD")));

        assertEquals(4, it.getDays().size());
        ItineraryDay first = it.getDays().get(0), last = it.getDays().get(3);
        assertEquals(ItemCategory.FLIGHT, first.getItems().get(0).category());
        assertTrue(first.getItems().get(0).isCountedInBudget());
        assertTrue(first.getItems().stream().anyMatch(i -> i.category() == ItemCategory.HOTEL));
        ItineraryItem back = last.getItems().get(last.getItems().size() - 1);
        assertTrue(back.getTitle().startsWith("Return flight"));
        assertFalse(back.isCountedInBudget(), "round-trip fare is counted once");
        assertEquals(1, it.allItems().stream().filter(i -> i.category() == ItemCategory.HOTEL).count(), "hotel counted once, priced per night");
        assertEquals(TripStatus.PLANNED, trip.getStatus());
    }

    @Test
    void interestsComeFirstAndActivitiesDoNotRepeatEarly() {
        TripPlan trip = TestData.trip(4, 1, "Food", "Art");
        Itinerary it = planner.generateItinerary(trip, engine.search(TestData.criteria(1, "MAD")));
        List<ActivityOption> acts = it.allItems().stream().map(ItineraryItem::getOption)
                .filter(o -> o instanceof ActivityOption).map(o -> (ActivityOption) o).toList();

        assertTrue(acts.get(0).matchesInterest("Food") || acts.get(0).matchesInterest("Art"));
        assertTrue(acts.get(1).matchesInterest("Food") || acts.get(1).matchesInterest("Art"));
        assertEquals(acts.size(), acts.stream().distinct().count(), "4-day trip = 5 activity slots, 6 sample activities");
    }

    @Test
    void dayTripHasNoHotelButBothFlights() {
        TripPlan trip = TestData.trip(1, 1);
        Itinerary it = planner.generateItinerary(trip, engine.search(TestData.criteria(1, "MAD")));
        ItineraryDay only = it.getDays().get(0);
        assertTrue(only.getItems().stream().noneMatch(i -> i.category() == ItemCategory.HOTEL));
        assertEquals(2, only.getItems().stream().filter(i -> i.category() == ItemCategory.FLIGHT).count(), titles(only).toString());
    }

    @Test
    void mealsOnlyAtOpenRestaurants() {
        TripPlan trip = TestData.trip(4, 1);
        Itinerary it = planner.generateItinerary(trip, engine.search(TestData.criteria(1, "MAD")));
        it.allItems().stream().filter(i -> i.getOption() instanceof RestaurantOption)
                .forEach(i -> assertTrue(((RestaurantOption) i.getOption()).isOpenAt(i.getStartTime()), i.getTitle()));
    }
}
