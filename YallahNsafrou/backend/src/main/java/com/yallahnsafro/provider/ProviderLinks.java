package com.yallahnsafro.provider;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Outbound links where the traveler can check or book an option (FR8). The app never books itself.
 */
public final class ProviderLinks {
    private ProviderLinks() {}

    public static String flightSearch(SearchCriteria c) {
        String q = "Flights from " + c.originAirport() + " to " + c.destinationAirport() + " on " + c.startDate()
                + " returning " + c.endDate();
        return "https://www.google.com/travel/flights?q=" + enc(q);
    }

    public static String hotelSearch(String hotelName, SearchCriteria c) {
        return "https://www.booking.com/searchresults.html?ss=" + enc(hotelName + ", " + c.destinationCity())
                + "&checkin=" + c.startDate() + "&checkout=" + c.endDate()
                + "&group_adults=" + c.travelers() + "&no_rooms=" + c.rooms();
    }

    public static String mapsSearch(String placeName, String city) {
        return "https://www.google.com/maps/search/?api=1&query=" + enc(placeName + ", " + city);
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
