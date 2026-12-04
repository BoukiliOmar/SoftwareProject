package com.yallahnsafro.model;

import java.time.LocalTime;

/**
 * One entry in a day's plan. Its price is the linked option's price unless the traveler
 * entered their own amount ({@link #setUserPrice}), which then takes priority.
 */
public class ItineraryItem {
    private final String itemId;
    private String title, notes;
    private LocalTime startTime, endTime;
    private int position;
    private TravelOption option;
    private PriceInfo userPrice;
    private boolean countedInBudget = true;

    public ItineraryItem(String id, String title) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Item id is required");
        this.itemId = id;
        setTitle(title);
    }

    public void editDetails(String title, String notes) { setTitle(title); this.notes = notes; }

    public String getItemId() { return itemId; }
    public String getTitle() { return title; }
    public void setTitle(String title) {
        if (title == null || title.isBlank()) throw new IllegalArgumentException("Item title is required");
        this.title = title;
    }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public void setTimes(LocalTime start, LocalTime end) {
        if (start != null && end != null && end.isBefore(start)) throw new IllegalArgumentException("End time precedes start time");
        startTime = start; endTime = end;
    }

    /** Position inside its day (0-based). Managed by {@link ItineraryDay}. */
    public int getPosition() { return position; }
    void setPosition(int position) { this.position = position; }

    public TravelOption getOption() { return option; }
    public void setOption(TravelOption option) { this.option = option; }

    public PriceInfo getUserPrice() { return userPrice; }
    public void setUserPrice(PriceInfo price) {
        if (price != null && price.getProvenance() != PriceProvenance.USER_ENTERED)
            throw new IllegalArgumentException("A price typed by the traveler must be labeled USER_ENTERED");
        this.userPrice = price;
    }

    /** The price used for the budget: user-entered first, then the option's price, else none. */
    public PriceInfo effectivePrice() {
        if (userPrice != null) return userPrice;
        return option == null ? null : option.getPrice();
    }

    public ItemCategory category() { return option == null ? ItemCategory.OTHER : option.getCategory(); }

    /** False for informational items (e.g. "Return flight" when the round-trip fare is already counted). */
    public boolean isCountedInBudget() { return countedInBudget; }
    public void setCountedInBudget(boolean counted) { this.countedInBudget = counted; }
}
