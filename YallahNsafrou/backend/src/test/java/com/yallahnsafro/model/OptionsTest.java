package com.yallahnsafro.model;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class OptionsTest {
    private static final PriceInfo P = PriceInfo.of("10", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_PERSON);

    @Test
    void restaurantOpeningHoursAreRespected() {
        RestaurantOption r = new RestaurantOption("R", "Bistro", "French", "Paris", P);
        assertTrue(r.isOpenAt(LocalTime.of(3, 0)), "unknown hours cannot rule it out");
        assertFalse(r.hasKnownHours());
        r.setOpeningHours("12:00-15:00,19:00-23:00");
        assertTrue(r.isOpenAt(LocalTime.of(13, 0)));     // used to return false: the old bug
        assertFalse(r.isOpenAt(LocalTime.of(16, 0)));
        assertFalse(r.isOpenAt(LocalTime.of(15, 0)), "closing time is exclusive");
    }

    @Test
    void openingHoursCanCrossMidnight() {
        RestaurantOption bar = new RestaurantOption("B", "Late bar", "Bar", "Paris", P);
        bar.setOpeningHours("20:00-02:00");
        assertTrue(bar.isOpenAt(LocalTime.of(23, 30)));
        assertTrue(bar.isOpenAt(LocalTime.of(1, 0)));
        assertFalse(bar.isOpenAt(LocalTime.of(12, 0)));
        assertThrows(IllegalArgumentException.class, () -> bar.setOpeningHours("noon to late"));
    }

    @Test
    void activityMustFinishBeforeClosing() {
        ActivityOption museum = new ActivityOption("A", "Museum", "Culture", "Paris", P);
        museum.setOpeningHours("09:00-18:00");
        museum.setDurationMinutes(120);
        assertTrue(museum.isAvailableAt(LocalTime.of(10, 0)));
        assertFalse(museum.isAvailableAt(LocalTime.of(17, 0)));
        assertTrue(museum.matchesInterest(" culture "));
    }

    @Test
    void hotelNightsAndValidation() {
        HotelOption h = new HotelOption("H", "Hotel", "Paris", P);
        h.setStay(java.time.LocalDate.of(2027, 4, 10), java.time.LocalDate.of(2027, 4, 13));
        assertEquals(3, h.numberOfNights());
        assertEquals("Paris", h.getAddress());
        assertThrows(IllegalArgumentException.class, () -> h.setStay(java.time.LocalDate.of(2027, 4, 10), java.time.LocalDate.of(2027, 4, 10)));
        assertThrows(IllegalArgumentException.class, () -> h.setStarRating(7f));
    }

    @Test
    void providerLinkMustBeHttp() {
        HotelOption h = new HotelOption("H", "Hotel", "Paris", P);
        assertThrows(IllegalArgumentException.class, () -> h.setProviderLink("javascript:alert(1)"));
        h.setProviderLink("https://example.com");
        assertEquals("https://example.com", h.getProviderLink());
    }
}
