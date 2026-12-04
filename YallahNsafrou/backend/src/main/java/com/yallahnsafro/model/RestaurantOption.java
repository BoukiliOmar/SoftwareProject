package com.yallahnsafro.model;

import java.time.LocalTime;

public class RestaurantOption extends TravelOption {
    private final String cuisine;
    private OpeningHours openingHours;   // null = unknown

    public RestaurantOption(String id, String name, String cuisine, String address, PriceInfo price) {
        super(id, name, address, price);
        this.cuisine = cuisine;
    }

    /**
     * True when the restaurant is open at the given time. When hours are unknown we cannot rule it out,
     * so it returns true; call {@link #hasKnownHours()} to show a "check hours" hint in the UI.
     */
    public boolean isOpenAt(LocalTime time) { return openingHours == null || openingHours.isOpenAt(time); }
    public boolean hasKnownHours() { return openingHours != null; }
    public String getCuisine() { return cuisine; }
    public String getAddress() { return getLocation(); }
    public String getOpeningHours() { return openingHours == null ? null : openingHours.toString(); }
    /** Format: "09:00-14:00,19:00-23:00". Pass null when unknown. */
    public void setOpeningHours(String hours) { openingHours = hours == null || hours.isBlank() ? null : OpeningHours.parse(hours); }
    @Override public ItemCategory getCategory() { return ItemCategory.RESTAURANT; }
}
