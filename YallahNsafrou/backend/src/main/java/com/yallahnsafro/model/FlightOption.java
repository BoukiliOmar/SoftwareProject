package com.yallahnsafro.model;

import java.time.Duration;
import java.time.LocalDateTime;

/** A flight offer. When return times are set, the price covers the round trip. */
public class FlightOption extends TravelOption {
    private final String origin, destination;
    private String airline, flightNumber;
    private LocalDateTime departureAt, arrivalAt;
    private LocalDateTime returnDepartureAt, returnArrivalAt;
    private int stops;

    public FlightOption(String id, String name, String origin, String destination, PriceInfo price) {
        super(id, name, origin + " - " + destination, price);
        this.origin = origin;
        this.destination = destination;
    }

    public void setFlightDetails(String airline, String flightNumber, LocalDateTime departure, LocalDateTime arrival) {
        checkOrder(departure, arrival);
        this.airline = airline; this.flightNumber = flightNumber;
        this.departureAt = departure; this.arrivalAt = arrival;
    }

    public void setReturnDetails(LocalDateTime departure, LocalDateTime arrival) {
        checkOrder(departure, arrival);
        if (arrivalAt != null && departure != null && departure.isBefore(arrivalAt))
            throw new IllegalArgumentException("Return flight departs before the outbound flight lands");
        this.returnDepartureAt = departure; this.returnArrivalAt = arrival;
    }

    private static void checkOrder(LocalDateTime departure, LocalDateTime arrival) {
        // Local times at origin/destination can look "reversed" across time zones only by < 1 day.
        if (departure != null && arrival != null && arrival.isBefore(departure.minusDays(1)))
            throw new IllegalArgumentException("Arrival precedes departure");
    }

    /** Outbound duration from local times; 0 if unknown. Use provider durations when available. */
    public int durationMinutes() {
        return departureAt == null || arrivalAt == null ? 0 : (int) Math.max(0, Duration.between(departureAt, arrivalAt).toMinutes());
    }

    public boolean isRoundTrip() { return returnDepartureAt != null; }
    public String getAirline() { return airline; }
    public String getFlightNumber() { return flightNumber; }
    public String getOrigin() { return origin; }
    public String getDestination() { return destination; }
    public LocalDateTime getDepartureAt() { return departureAt; }
    public LocalDateTime getArrivalAt() { return arrivalAt; }
    public LocalDateTime getReturnDepartureAt() { return returnDepartureAt; }
    public LocalDateTime getReturnArrivalAt() { return returnArrivalAt; }
    public int getStops() { return stops; }
    public void setStops(int stops) { if (stops < 0) throw new IllegalArgumentException("Stops cannot be negative"); this.stops = stops; }
    @Override public ItemCategory getCategory() { return ItemCategory.FLIGHT; }
}
