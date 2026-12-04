package com.yallahnsafro.provider;

import com.yallahnsafro.model.HotelOption;
import java.util.List;

public interface HotelProvider {
    String name();
    /** Hotels with a price per night for the whole group (all rooms), cheapest first. */
    List<HotelOption> searchHotels(SearchCriteria criteria) throws ProviderException;

    /**
     * A cheap call that only checks the key is accepted (run once at startup, result shown in the log
     * and in /api/health). Throws {@link ProviderException} with reason KEY_REJECTED for a bad key.
     */
    default void checkKey() throws ProviderException {}
}
