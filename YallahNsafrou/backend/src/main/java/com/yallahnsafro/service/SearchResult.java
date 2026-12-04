package com.yallahnsafro.service;

import com.yallahnsafro.model.ActivityOption;
import com.yallahnsafro.model.FlightOption;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.model.ItemCategory;
import com.yallahnsafro.model.RestaurantOption;
import java.util.List;
import java.util.Map;

/**
 * Options found for a trip, plus which source answered each category and any warnings
 * (e.g. "Duffel unavailable, showing sample flights") for the UI to display.
 */
public record SearchResult(List<FlightOption> flights, List<HotelOption> hotels,
                           List<RestaurantOption> restaurants, List<ActivityOption> activities,
                           Map<ItemCategory, String> sources, List<String> warnings) {
    public SearchResult {
        flights = List.copyOf(flights);
        hotels = List.copyOf(hotels);
        restaurants = List.copyOf(restaurants);
        activities = List.copyOf(activities);
        sources = Map.copyOf(sources);
        warnings = List.copyOf(warnings);
    }

    public boolean usedFallback() { return !warnings.isEmpty(); }
}
