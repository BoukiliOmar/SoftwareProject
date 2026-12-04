package com.yallahnsafro.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** A place to stay. Its price should use {@link PricingUnit#PER_NIGHT}. */
public class HotelOption extends TravelOption {
    private LocalDate checkIn, checkOut;
    private Float starRating;

    public HotelOption(String id, String name, String address, PriceInfo price) {
        super(id, name, address, price);
    }

    public void setStay(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn != null && checkOut != null && !checkOut.isAfter(checkIn))
            throw new IllegalArgumentException("Check-out must be after check-in");
        this.checkIn = checkIn; this.checkOut = checkOut;
    }

    public int numberOfNights() { return checkIn == null || checkOut == null ? 0 : (int) ChronoUnit.DAYS.between(checkIn, checkOut); }
    public String getAddress() { return getLocation(); }
    public LocalDate getCheckIn() { return checkIn; }
    public LocalDate getCheckOut() { return checkOut; }
    public Float getStarRating() { return starRating; }
    public void setStarRating(Float rating) {
        if (rating != null && (rating < 0 || rating > 5)) throw new IllegalArgumentException("Star rating must be between 0 and 5");
        starRating = rating;
    }
    @Override public ItemCategory getCategory() { return ItemCategory.HOTEL; }
}
