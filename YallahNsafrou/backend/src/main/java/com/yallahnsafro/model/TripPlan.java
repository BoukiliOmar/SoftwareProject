package com.yallahnsafro.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

public class TripPlan {
    public static final int MAX_TRIP_DAYS = 60;
    public static final int MAX_TRAVELERS = 20;

    private final String planId;
    private String destination, departureCity;
    private LocalDate startDate, endDate;
    private int numberOfTravelers;
    private TripStatus status = TripStatus.DRAFT;
    private LocalDateTime lastModifiedAt = LocalDateTime.now();
    private TravelPreferences preferences;
    private BudgetEstimate budgetEstimate;
    private Itinerary itinerary;

    public TripPlan(String id, String destination, String departureCity, LocalDate start, LocalDate end,
                    int travelers, TravelPreferences preferences) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Plan id is required");
        this.planId = id;
        this.preferences = Objects.requireNonNull(preferences, "Travel preferences are required");
        updateTripDetails(destination, departureCity, start, end, travelers);
    }

    /** FR1: a trip can be given as a start date plus a number of days instead of two dates. */
    public static TripPlan ofDuration(String id, String destination, String departureCity, LocalDate start,
                                      int days, int travelers, TravelPreferences preferences) {
        if (days < 1) throw new IllegalArgumentException("A trip lasts at least 1 day");
        return new TripPlan(id, destination, departureCity, start, start == null ? null : start.plusDays(days - 1L), travelers, preferences);
    }

    /** Validates and applies the trip details (FR11: clear messages for invalid input). */
    public void updateTripDetails(String destination, String departureCity, LocalDate start, LocalDate end, int travelers) {
        if (destination == null || destination.isBlank()) throw new IllegalArgumentException("Destination is required");
        if (departureCity == null || departureCity.isBlank()) throw new IllegalArgumentException("Departure city is required");
        if (destination.trim().equalsIgnoreCase(departureCity.trim())) throw new IllegalArgumentException("Destination must differ from the departure city");
        if (start == null || end == null) throw new IllegalArgumentException("Start and end dates are required");
        if (end.isBefore(start)) throw new IllegalArgumentException("End date cannot be before start date");
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_TRIP_DAYS) throw new IllegalArgumentException("Trips are limited to " + MAX_TRIP_DAYS + " days");
        if (travelers < 1) throw new IllegalArgumentException("At least one traveler is required");
        if (travelers > MAX_TRAVELERS) throw new IllegalArgumentException("At most " + MAX_TRAVELERS + " travelers per plan");
        boolean changed = this.startDate != null;
        this.destination = destination.trim();
        this.departureCity = departureCity.trim();
        this.startDate = start;
        this.endDate = end;
        this.numberOfTravelers = travelers;
        if (changed) invalidateGeneratedContent();
        touch();
    }

    /** Rejects trips that start in the past. Call this when the traveler submits the form. */
    public void requireFutureStart(LocalDate today) {
        if (startDate.isBefore(today)) throw new IllegalArgumentException("Start date cannot be in the past");
    }

    /** Changing the trip or preferences makes the old itinerary and budget out of date. */
    private void invalidateGeneratedContent() {
        itinerary = null;
        budgetEstimate = null;
        status = TripStatus.DRAFT;
    }

    public int numberOfDays() { return (int) ChronoUnit.DAYS.between(startDate, endDate) + 1; }
    public int numberOfNights() { return (int) ChronoUnit.DAYS.between(startDate, endDate); }

    public void setItinerary(Itinerary itinerary) {
        this.itinerary = itinerary;
        this.budgetEstimate = null;   // must be recalculated for the new itinerary
        this.status = itinerary == null ? TripStatus.DRAFT : TripStatus.PLANNED;
        touch();
    }

    public void setBudgetEstimate(BudgetEstimate estimate) { budgetEstimate = estimate; touch(); }

    public void editTravelPreferences(TravelPreferences preferences) {
        this.preferences = Objects.requireNonNull(preferences, "Travel preferences are required");
        invalidateGeneratedContent();
        touch();
    }

    public void touch() { lastModifiedAt = LocalDateTime.now(); }
    public String getPlanId() { return planId; }
    public String getDestination() { return destination; }
    public String getDepartureCity() { return departureCity; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public int getNumberOfTravelers() { return numberOfTravelers; }
    public TripStatus getStatus() { return status; }
    public TravelPreferences getPreferences() { return preferences; }
    public BudgetEstimate getBudgetEstimate() { return budgetEstimate; }
    public Itinerary getItinerary() { return itinerary; }
    public LocalDateTime getLastModifiedAt() { return lastModifiedAt; }
}
