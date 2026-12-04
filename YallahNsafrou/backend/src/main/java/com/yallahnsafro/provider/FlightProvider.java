package com.yallahnsafro.provider;

import com.yallahnsafro.model.FlightOption;
import java.util.List;

public interface FlightProvider {
    String name();
    /** Round-trip offers, cheapest first. Prices are per person. */
    List<FlightOption> searchFlights(SearchCriteria criteria) throws ProviderException;

    /**
     * A cheap call that only checks the key is accepted (run once at startup, result shown in the log
     * and in /api/health). Throws {@link ProviderException} with reason KEY_REJECTED for a bad key.
     */
    default void checkKey() throws ProviderException {}
}
