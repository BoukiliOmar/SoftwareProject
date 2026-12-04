package com.yallahnsafro.model;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class PriceInfoTest {
    @Test
    void livePriceNeedsRetrievalTimeAndProvider() {
        var noTime = PriceInfo.builder(BigDecimal.TEN, "EUR", PriceProvenance.LIVE).provider("Duffel");
        assertThrows(IllegalArgumentException.class, noTime::build);
        var noProvider = PriceInfo.builder(BigDecimal.TEN, "EUR", PriceProvenance.LIVE).retrievedAt(LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, noProvider::build);
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> PriceInfo.of("-1", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_PERSON));
        assertThrows(NullPointerException.class, () -> PriceInfo.builder(BigDecimal.ONE, "MAD", null).build());
        assertThrows(IllegalArgumentException.class, () -> PriceInfo.builder(BigDecimal.ONE, "MAD", PriceProvenance.ESTIMATE)
                .range(new BigDecimal("5"), new BigDecimal("2")).build());
    }

    @Test
    void staleAfter24HoursOnlyForLivePrices() {
        LocalDateTime t = LocalDateTime.of(2027, 1, 1, 12, 0);
        PriceInfo live = PriceInfo.builder(BigDecimal.TEN, "EUR", PriceProvenance.LIVE).provider("LiteAPI").retrievedAt(t).build();
        assertFalse(live.isStale(t.plusHours(23)));
        assertTrue(live.isStale(t.plusHours(25)));
        assertFalse(PriceInfo.of("10", "EUR", PriceProvenance.SAMPLE, PricingUnit.PER_PERSON).isStale());
    }

    @Test
    void displayLabelShowsProviderAndTimeForLivePrices() {
        PriceInfo live = PriceInfo.builder(BigDecimal.TEN, "eur", PriceProvenance.LIVE).provider("Duffel")
                .retrievedAt(LocalDateTime.of(2027, 1, 1, 9, 30, 15)).build();
        assertEquals("Live · Duffel · 2027-01-01 09:30", live.displayLabel());
        assertEquals("EUR", live.getCurrency());
        assertEquals("User-entered", PriceInfo.of("1", "MAD", PriceProvenance.USER_ENTERED, PricingUnit.PER_GROUP).displayLabel());
    }
}
