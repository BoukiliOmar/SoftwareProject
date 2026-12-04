package com.yallahnsafro.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class Itinerary {
    private final String itineraryId;
    private final LocalDateTime generatedAt;
    private LocalDateTime lastEditedAt;
    private final List<ItineraryDay> days = new ArrayList<>();

    public Itinerary(String id) {
        itineraryId = id;
        generatedAt = LocalDateTime.now();
        lastEditedAt = generatedAt;
    }

    public void addDay(ItineraryDay day) {
        if (getDay(day.getDayNumber()).isPresent()) throw new IllegalArgumentException("Day " + day.getDayNumber() + " already exists");
        day.attachTo(this);
        days.add(day);
        markEdited();
    }

    public Optional<ItineraryDay> getDay(int number) {
        return days.stream().filter(d -> d.getDayNumber() == number).findFirst();
    }

    /** Every item of every day, in order. */
    public List<ItineraryItem> allItems() {
        return days.stream().flatMap(d -> d.getItems().stream()).toList();
    }

    void markEdited() { lastEditedAt = LocalDateTime.now(); }
    public String getItineraryId() { return itineraryId; }
    public List<ItineraryDay> getDays() { return Collections.unmodifiableList(days); }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public LocalDateTime getLastEditedAt() { return lastEditedAt; }
}
