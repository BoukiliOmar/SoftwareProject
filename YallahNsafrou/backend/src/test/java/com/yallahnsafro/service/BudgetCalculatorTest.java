package com.yallahnsafro.service;

import static org.junit.jupiter.api.Assertions.*;

import com.yallahnsafro.TestData;
import com.yallahnsafro.model.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class BudgetCalculatorTest {
    private final BudgetCalculator calculator = new BudgetCalculator(new FixedRateCurrencyConverter());

    private static ItineraryItem item(String id, TravelOption option) {
        ItineraryItem i = new ItineraryItem(id, option.getName());
        i.setOption(option);
        return i;
    }

    private static TripPlan tripWith(ItineraryItem... items) {
        TripPlan trip = TestData.trip(4, 2);          // 4 days = 3 nights, 2 travelers
        Itinerary it = new Itinerary("I1");
        ItineraryDay day = new ItineraryDay(1, TestData.START);
        for (ItineraryItem i : items) day.addItem(i);
        it.addDay(day);
        trip.setItinerary(it);
        return trip;
    }

    @Test
    void scalesPricesByTravelersAndNights() {
        FlightOption flight = new FlightOption("F", "Flight", "RBA", "CDG", PriceInfo.of("2000", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_PERSON));
        HotelOption hotel = new HotelOption("H", "Hotel", "Paris", PriceInfo.of("800", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_NIGHT));
        ActivityOption taxi = new ActivityOption("A", "Private transfer", "Transport", "Paris", PriceInfo.of("300", "MAD", PriceProvenance.ESTIMATE, PricingUnit.PER_GROUP));
        TripPlan trip = tripWith(item("1", flight), item("2", hotel), item("3", taxi));

        BudgetEstimate b = calculator.calculateBudget(trip);
        assertEquals(new BigDecimal("4000.00"), b.categoryTotal(ItemCategory.FLIGHT));
        assertEquals(new BigDecimal("2400.00"), b.categoryTotal(ItemCategory.HOTEL));
        assertEquals(new BigDecimal("300.00"), b.categoryTotal(ItemCategory.ACTIVITY));
        assertEquals(new BigDecimal("6700.00"), b.getTotalAmount());
        assertTrue(b.validateTotal(), "acceptance criterion 2: category totals equal the total");
        assertSame(b, trip.getBudgetEstimate());
    }

    @Test
    void userEnteredPriceOverridesOptionPrice() {
        RestaurantOption r = new RestaurantOption("R", "Bistro", "French", "Paris", PriceInfo.of("200", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_PERSON));
        ItineraryItem i = item("1", r);
        i.setUserPrice(PriceInfo.of("150", "MAD", PriceProvenance.USER_ENTERED, PricingUnit.PER_PERSON));
        BudgetEstimate b = calculator.calculateBudget(tripWith(i));
        assertEquals(new BigDecimal("300.00"), b.getTotalAmount());
        assertTrue(b.getProvenances().contains(PriceProvenance.USER_ENTERED));
    }

    @Test
    void convertedLivePricesBecomeEstimates() {
        PriceInfo eur = PriceInfo.builder(new BigDecimal("92"), "EUR", PriceProvenance.LIVE)
                .unit(PricingUnit.PER_PERSON).provider("Duffel").retrievedAt(LocalDateTime.now()).build();
        FlightOption f = new FlightOption("F", "Flight", "RBA", "CDG", eur);
        BudgetEstimate b = calculator.calculateBudget(tripWith(item("1", f)));
        assertEquals(new BigDecimal("2000.00"), b.getTotalAmount(), "92 EUR = 100 USD = 1000 MAD, x2 travelers");
        assertFalse(b.isFullyLive());
        assertTrue(b.getProvenances().contains(PriceProvenance.ESTIMATE));
    }

    @Test
    void informationalItemsAreNotCounted() {
        FlightOption f = new FlightOption("F", "Flight", "RBA", "CDG", PriceInfo.of("1000", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_PERSON));
        ItineraryItem out = item("1", f), back = item("2", f);
        back.setCountedInBudget(false);
        assertEquals(new BigDecimal("2000.00"), calculator.calculateBudget(tripWith(out, back)).getTotalAmount());
    }

    @Test
    void requiresAnItinerary() {
        assertThrows(IllegalStateException.class, () -> calculator.calculateBudget(TestData.trip(3, 1)));
    }
}
