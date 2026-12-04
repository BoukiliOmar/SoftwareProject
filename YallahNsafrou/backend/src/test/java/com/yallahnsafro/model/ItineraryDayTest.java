package com.yallahnsafro.model;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ItineraryDayTest {
    private static ItineraryDay dayWith(String... ids) {
        ItineraryDay d = new ItineraryDay(1, LocalDate.of(2027, 4, 10));
        for (String id : ids) d.addItem(new ItineraryItem(id, "Item " + id));
        return d;
    }

    private static List<String> order(ItineraryDay d) { return d.getItems().stream().map(ItineraryItem::getItemId).toList(); }

    private static void assertPositionsConsecutive(ItineraryDay d) {
        for (int i = 0; i < d.getItems().size(); i++) assertEquals(i, d.getItems().get(i).getPosition());
    }

    @Test
    void addAppendsWithConsecutivePositions() {
        ItineraryDay d = dayWith("a", "b", "c");
        assertEquals(List.of("a", "b", "c"), order(d));
        assertPositionsConsecutive(d);
    }

    @Test
    void moveReordersAndRenumbers() {
        ItineraryDay d = dayWith("a", "b", "c", "d");
        d.moveItem("d", 0);
        assertEquals(List.of("d", "a", "b", "c"), order(d));
        d.moveItem("a", 3);
        assertEquals(List.of("d", "b", "c", "a"), order(d));
        assertPositionsConsecutive(d);
        assertThrows(IndexOutOfBoundsException.class, () -> d.moveItem("a", 4));
    }

    @Test
    void removeAndInsertRenumber() {
        ItineraryDay d = dayWith("a", "b", "c");
        assertTrue(d.removeItem("b"));
        assertFalse(d.removeItem("zzz"));
        d.insertItem(1, new ItineraryItem("x", "Inserted"));
        assertEquals(List.of("a", "x", "c"), order(d));
        assertPositionsConsecutive(d);
        assertThrows(IllegalArgumentException.class, () -> d.addItem(new ItineraryItem("a", "duplicate")));
    }

    @Test
    void itemsCannotBeChangedFromOutside() {
        ItineraryDay d = dayWith("a");
        assertThrows(UnsupportedOperationException.class, () -> d.getItems().clear());
    }

    @Test
    void editingADayUpdatesItineraryTimestamp() throws InterruptedException {
        Itinerary it = new Itinerary("I");
        ItineraryDay d = dayWith("a");
        it.addDay(d);
        var before = it.getLastEditedAt();
        Thread.sleep(5);
        d.editItem("a", "Louvre", "Book ahead");
        assertTrue(it.getLastEditedAt().isAfter(before));
        assertEquals("Louvre", d.getItem("a").orElseThrow().getTitle());
    }

    @Test
    void userPriceMustBeLabeledUserEntered() {
        ItineraryItem i = new ItineraryItem("a", "Taxi");
        assertThrows(IllegalArgumentException.class,
                () -> i.setUserPrice(PriceInfo.of("50", "MAD", PriceProvenance.SAMPLE, PricingUnit.PER_GROUP)));
    }
}
