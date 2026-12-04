package com.yallahnsafro.provider;

import com.yallahnsafro.model.TripPlan;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * What to search for. Airports use 3-letter IATA codes (e.g. RBA, CDG); the country uses an
 * ISO-3166 alpha-2 code (e.g. FR); the currency an ISO-4217 code (e.g. MAD).
 * <p>
 * Airports are only needed for flights: a hotel search may leave them blank. If given, they must be
 * valid codes. {@code latitude}/{@code longitude} are optional (the destination centre); hotel search
 * uses them when the provider does not know the destination by its city name (e.g. "Bali").
 */
public record SearchCriteria(String originAirport, String destinationAirport, String destinationCity,
                             String destinationCountry, LocalDate startDate, LocalDate endDate,
                             int travelers, String currency, String guestNationality,
                             Double latitude, Double longitude) {
    public SearchCriteria {
        originAirport = optionalCode(originAirport, 3, "Origin airport");
        destinationAirport = optionalCode(destinationAirport, 3, "Destination airport");
        requireCode(destinationCountry, 2, "Destination country");
        requireCode(currency, 3, "Currency");
        requireCode(guestNationality, 2, "Guest nationality");
        if (destinationCity == null || destinationCity.isBlank()) throw new IllegalArgumentException("Destination city is required");
        if (startDate == null || endDate == null || endDate.isBefore(startDate)) throw new IllegalArgumentException("Invalid dates");
        if (travelers < 1) throw new IllegalArgumentException("At least one traveler is required");
        if ((latitude == null) != (longitude == null)) throw new IllegalArgumentException("Give both latitude and longitude, or neither");
        if (latitude != null && (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180))
            throw new IllegalArgumentException("Invalid coordinates");
        destinationCity = destinationCity.trim();
        destinationCountry = destinationCountry.toUpperCase();
        currency = currency.toUpperCase();
        guestNationality = guestNationality.toUpperCase();
    }

    /** Criteria without destination coordinates. */
    public SearchCriteria(String originAirport, String destinationAirport, String destinationCity,
                          String destinationCountry, LocalDate startDate, LocalDate endDate,
                          int travelers, String currency, String guestNationality) {
        this(originAirport, destinationAirport, destinationCity, destinationCountry, startDate, endDate,
                travelers, currency, guestNationality, null, null);
    }

    /** Builds criteria from a trip plan plus the codes the UI resolved from the city names. */
    public static SearchCriteria fromTrip(TripPlan trip, String originAirport, String destinationAirport,
                                          String destinationCountry, String guestNationality) {
        return new SearchCriteria(originAirport, destinationAirport, trip.getDestination(), destinationCountry,
                trip.getStartDate(), trip.getEndDate(), trip.getNumberOfTravelers(),
                trip.getPreferences().getCurrency(), guestNationality);
    }

    /** True when both airports are known — required for a flight search. */
    public boolean hasAirports() { return !originAirport.isEmpty() && !destinationAirport.isEmpty(); }

    public boolean hasCoordinates() { return latitude != null; }

    public int nights() { return (int) Math.max(1, ChronoUnit.DAYS.between(startDate, endDate)); }

    /** Rooms needed assuming two adults per room. */
    public int rooms() { return (travelers + 1) / 2; }

    private static String optionalCode(String value, int length, String what) {
        if (value == null || value.isBlank()) return "";
        requireCode(value.trim(), length, what);
        return value.trim().toUpperCase();
    }

    private static void requireCode(String value, int length, String what) {
        if (value == null || !value.matches("[A-Za-z]{" + length + "}"))
            throw new IllegalArgumentException(what + " must be a " + length + "-letter code");
    }
}
