package com.yallahnsafro.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** One day of the itinerary. Items are kept in order; positions are always 0..n-1. */
public class ItineraryDay {
    private final int dayNumber;
    private final LocalDate date;
    private String notes;
    private final List<ItineraryItem> items = new ArrayList<>();
    private Itinerary owner;

    public ItineraryDay(int dayNumber, LocalDate date) {
        if (dayNumber < 1) throw new IllegalArgumentException("Day numbers start at 1");
        this.dayNumber = dayNumber;
        this.date = date;
    }

    void attachTo(Itinerary itinerary) { this.owner = itinerary; }

    /** Adds the item at the end of the day. */
    public void addItem(ItineraryItem item) { insertItem(items.size(), item); }

    /** Adds the item at the given index (0 = first). */
    public void insertItem(int index, ItineraryItem item) {
        if (item == null) throw new IllegalArgumentException("Item is required");
        if (getItem(item.getItemId()).isPresent()) throw new IllegalArgumentException("Item already in this day: " + item.getItemId());
        if (index < 0 || index > items.size()) throw new IndexOutOfBoundsException("Invalid position " + index);
        items.add(index, item);
        renumber();
    }

    public boolean removeItem(String itemId) {
        boolean removed = items.removeIf(i -> i.getItemId().equals(itemId));
        if (removed) renumber();
        return removed;
    }

    /** Moves an item to a new index and shifts the others (FR4: reorder). */
    public void moveItem(String itemId, int newIndex) {
        ItineraryItem item = getItem(itemId).orElseThrow(() -> new IllegalArgumentException("No item " + itemId));
        if (newIndex < 0 || newIndex >= items.size()) throw new IndexOutOfBoundsException("Invalid position " + newIndex);
        items.remove(item);
        items.add(newIndex, item);
        renumber();
    }

    public void editItem(String itemId, String title, String notes) {
        getItem(itemId).orElseThrow(() -> new IllegalArgumentException("No item " + itemId)).editDetails(title, notes);
        markEdited();
    }

    private void renumber() {
        for (int i = 0; i < items.size(); i++) items.get(i).setPosition(i);
        markEdited();
    }

    private void markEdited() { if (owner != null) owner.markEdited(); }

    public Optional<ItineraryItem> getItem(String itemId) {
        return items.stream().filter(i -> i.getItemId().equals(itemId)).findFirst();
    }
    public int getDayNumber() { return dayNumber; }
    public LocalDate getDate() { return date; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; markEdited(); }
    /** Read-only view; use addItem / moveItem / removeItem to change it. */
    public List<ItineraryItem> getItems() { return Collections.unmodifiableList(items); }
}
