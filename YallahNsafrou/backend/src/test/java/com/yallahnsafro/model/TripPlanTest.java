package com.yallahnsafro.model;

import static org.junit.jupiter.api.Assertions.*;

import com.yallahnsafro.TestData;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class TripPlanTest {
    private final TravelPreferences prefs = new TravelPreferences(new BigDecimal("5000"), "mad");
    private final LocalDate d = LocalDate.of(2027, 4, 10);

    private String error(Runnable r) { return assertThrows(IllegalArgumentException.class, r::run).getMessage(); }

    @Test
    void rejectsInvalidInputWithClearMessages() {   // FR11
        assertEquals("End date cannot be before start date", error(() -> new TripPlan("T", "Paris", "Rabat", d, d.minusDays(1), 1, prefs)));
        assertEquals("Destination is required", error(() -> new TripPlan("T", " ", "Rabat", d, d, 1, prefs)));
        assertEquals("Departure city is required", error(() -> new TripPlan("T", "Paris", "", d, d, 1, prefs)));
        assertEquals("Destination must differ from the departure city", error(() -> new TripPlan("T", "Paris", "paris", d, d, 1, prefs)));
        assertEquals("At least one traveler is required", error(() -> new TripPlan("T", "Paris", "Rabat", d, d, 0, prefs)));
        assertTrue(error(() -> new TripPlan("T", "Paris", "Rabat", d, d.plusDays(90), 1, prefs)).contains("60 days"));
        TripPlan ok = new TripPlan("T", "Paris", "Rabat", d, d.plusDays(2), 1, prefs);
        assertEquals("Destination is required", error(() -> ok.updateTripDetails("", "Rabat", d, d, 1)));
        assertEquals("Start date cannot be in the past", error(() -> ok.requireFutureStart(d.plusDays(1))));
    }

    @Test
    void durationAlternativeToEndDate() {   // FR1: "dates or duration"
        TripPlan t = TripPlan.ofDuration("T", "Paris", "Rabat", d, 5, 2, prefs);
        assertEquals(d.plusDays(4), t.getEndDate());
        assertEquals(5, t.numberOfDays());
        assertEquals(4, t.numberOfNights());
    }

    @Test
    void editingTripOrPreferencesInvalidatesItineraryAndBudget() {
        TripPlan t = TestData.trip(3, 1);
        t.setItinerary(new Itinerary("I"));
        t.setBudgetEstimate(new BudgetEstimate("B", "MAD"));
        assertEquals(TripStatus.PLANNED, t.getStatus());

        t.updateTripDetails("Lyon", "Rabat", d, d.plusDays(2), 1);
        assertNull(t.getItinerary());
        assertNull(t.getBudgetEstimate());
        assertEquals(TripStatus.DRAFT, t.getStatus());

        t.setItinerary(new Itinerary("I2"));
        t.editTravelPreferences(new TravelPreferences(new BigDecimal("100"), "EUR"));
        assertNull(t.getItinerary());
    }

    @Test
    void preferencesValidateAndAreReadOnlyFromOutside() {
        assertEquals("MAD", prefs.getCurrency());
        assertThrows(IllegalArgumentException.class, () -> new TravelPreferences(BigDecimal.ZERO, "MAD"));
        assertThrows(IllegalArgumentException.class, () -> prefs.setCurrency("dirham"));
        prefs.addInterest("Culture");
        prefs.addInterest(" culture ");
        assertEquals(1, prefs.getInterests().size());
        assertThrows(UnsupportedOperationException.class, () -> prefs.getInterests().add("x"));
    }
}
