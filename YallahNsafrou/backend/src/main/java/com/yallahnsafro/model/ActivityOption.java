package com.yallahnsafro.model;

import java.time.LocalTime;

public class ActivityOption extends TravelOption {
    private final String activityType;
    private Integer durationMinutes;
    private OpeningHours openingHours;   // null = unknown

    public ActivityOption(String id, String name, String type, String address, PriceInfo price) {
        super(id, name, address, price);
        this.activityType = type;
    }

    /** True when the activity can be started at this time and finished before closing (if hours are known). */
    public boolean isAvailableAt(LocalTime start) {
        if (openingHours == null) return true;
        if (!openingHours.isOpenAt(start)) return false;
        if (durationMinutes == null || durationMinutes == 0) return true;
        LocalTime lastMinute = start.plusMinutes(durationMinutes - 1L);
        return lastMinute.isAfter(start) && openingHours.isOpenAt(lastMinute);
    }

    /** True if the activity type matches one of the traveler's interests (case-insensitive). */
    public boolean matchesInterest(String interest) {
        return activityType != null && interest != null && activityType.equalsIgnoreCase(interest.trim());
    }

    public String getActivityType() { return activityType; }
    public String getAddress() { return getLocation(); }
    public Integer getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(Integer minutes) {
        if (minutes != null && minutes < 0) throw new IllegalArgumentException("Duration cannot be negative");
        durationMinutes = minutes;
    }
    public String getOpeningHours() { return openingHours == null ? null : openingHours.toString(); }
    public void setOpeningHours(String hours) { openingHours = hours == null || hours.isBlank() ? null : OpeningHours.parse(hours); }
    @Override public ItemCategory getCategory() { return ItemCategory.ACTIVITY; }
}
