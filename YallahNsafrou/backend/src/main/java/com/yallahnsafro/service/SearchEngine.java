package com.yallahnsafro.service;

import com.yallahnsafro.model.ItemCategory;
import com.yallahnsafro.provider.FlightProvider;
import com.yallahnsafro.provider.HotelProvider;
import com.yallahnsafro.provider.PlacesProvider;
import com.yallahnsafro.provider.ProviderException;
import com.yallahnsafro.provider.SampleDataProvider;
import com.yallahnsafro.provider.SearchCriteria;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Asks each live provider for options and falls back to labeled sample data when a provider
 * is not configured, fails or returns nothing (FR10 / NFR7: the app keeps working during outages).
 */
public class SearchEngine {
    private final Optional<FlightProvider> flights;
    private final Optional<HotelProvider> hotels;
    private final Optional<PlacesProvider> places;
    private final SampleDataProvider fallback;

    public SearchEngine(FlightProvider flights, HotelProvider hotels, PlacesProvider places, SampleDataProvider fallback) {
        this.flights = Optional.ofNullable(flights);
        this.hotels = Optional.ofNullable(hotels);
        this.places = Optional.ofNullable(places);
        this.fallback = fallback;
    }

    @FunctionalInterface
    private interface Call<P, T> { List<T> apply(P provider) throws ProviderException; }

    public SearchResult search(SearchCriteria c) {
        Map<ItemCategory, String> sources = new EnumMap<>(ItemCategory.class);
        List<String> warnings = new ArrayList<>();
        var f = fetch(ItemCategory.FLIGHT, flights, p -> p.searchFlights(c), p -> p.name(), fallback.searchFlights(c), sources, warnings);
        var h = fetch(ItemCategory.HOTEL, hotels, p -> p.searchHotels(c), p -> p.name(), fallback.searchHotels(c), sources, warnings);
        var r = fetch(ItemCategory.RESTAURANT, places, p -> p.searchRestaurants(c), p -> p.name(), fallback.searchRestaurants(c), sources, warnings);
        var a = fetch(ItemCategory.ACTIVITY, places, p -> p.searchActivities(c), p -> p.name(), fallback.searchActivities(c), sources, warnings);
        return new SearchResult(f, h, r, a, sources, warnings);
    }

    private <P, T> List<T> fetch(ItemCategory category, Optional<P> live, Call<P, T> call,
                                 java.util.function.Function<P, String> name, List<T> sample,
                                 Map<ItemCategory, String> sources, List<String> warnings) {
        if (live.isPresent()) {
            P provider = live.get();
            try {
                List<T> result = call.apply(provider);
                if (!result.isEmpty()) {
                    sources.put(category, name.apply(provider));
                    return result;
                }
                warnings.add(name.apply(provider) + " returned no " + label(category) + "; showing sample data.");
            } catch (ProviderException | RuntimeException e) {
                warnings.add(name.apply(provider) + " unavailable for " + label(category) + " (" + e.getMessage() + "); showing sample data.");
            }
        }
        sources.put(category, fallback.name());
        return sample;
    }

    private static String label(ItemCategory c) { return c.name().toLowerCase() + "s"; }
}
