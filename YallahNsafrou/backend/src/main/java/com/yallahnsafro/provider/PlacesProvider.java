package com.yallahnsafro.provider;

import com.yallahnsafro.model.ActivityOption;
import com.yallahnsafro.model.RestaurantOption;
import java.util.List;

/** Restaurants and attractions. Planned live source: Google Places API (New). */
public interface PlacesProvider {
    String name();
    List<RestaurantOption> searchRestaurants(SearchCriteria criteria) throws ProviderException;
    List<ActivityOption> searchActivities(SearchCriteria criteria) throws ProviderException;
}
