package com.yallahnsafro.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** The person using the app. Saving and loading plans is the repository's job, not the traveler's. */
public class Traveler {
    private final String travelerId;
    private String displayName;
    private final List<TripPlan> tripPlans = new ArrayList<>();

    public Traveler(String id, String displayName) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Traveler id is required");
        travelerId = id;
        this.displayName = displayName;
    }

    public void addTripPlan(TripPlan plan) {
        if (findTripPlan(plan.getPlanId()).isPresent()) throw new IllegalArgumentException("Plan already added: " + plan.getPlanId());
        tripPlans.add(plan);
    }
    public boolean removeTripPlan(String id) { return tripPlans.removeIf(p -> p.getPlanId().equals(id)); }
    public Optional<TripPlan> findTripPlan(String id) { return tripPlans.stream().filter(p -> p.getPlanId().equals(id)).findFirst(); }
    public String getTravelerId() { return travelerId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String name) { displayName = name; }
    public List<TripPlan> getTripPlans() { return Collections.unmodifiableList(tripPlans); }
}
