package com.yallahnsafro.repository;

import com.yallahnsafro.model.TripPlan;
import java.util.List;
import java.util.Optional;

public interface TripPlanRepository {
    void save(TripPlan plan);
    Optional<TripPlan> load(String planId);
    List<TripPlan> findAll();
    boolean delete(String planId);
}
