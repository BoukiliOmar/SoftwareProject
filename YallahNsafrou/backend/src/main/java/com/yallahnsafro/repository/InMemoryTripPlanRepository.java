package com.yallahnsafro.repository;

import com.yallahnsafro.model.TripPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps plans in memory (lost on restart). Replace with a database-backed implementation for FR7. */
public class InMemoryTripPlanRepository implements TripPlanRepository {
    private final Map<String, TripPlan> plans = new ConcurrentHashMap<>();

    @Override public void save(TripPlan plan) {
        if (plan == null) throw new IllegalArgumentException("Plan is required");
        plan.touch();
        plans.put(plan.getPlanId(), plan);
    }
    @Override public Optional<TripPlan> load(String id) { return id == null ? Optional.empty() : Optional.ofNullable(plans.get(id)); }
    @Override public List<TripPlan> findAll() {
        List<TripPlan> all = new ArrayList<>(plans.values());
        all.sort(Comparator.comparing(TripPlan::getLastModifiedAt).reversed());
        return all;
    }
    @Override public boolean delete(String id) { return id != null && plans.remove(id) != null; }
}
