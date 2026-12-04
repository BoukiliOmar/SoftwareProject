package com.yallahnsafro.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TravelPreferences {
    private BigDecimal maximumBudget;
    private String currency;
    private final List<String> interests = new ArrayList<>();
    private final List<String> activities = new ArrayList<>();
    private final List<String> preferredTimeSlots = new ArrayList<>();

    public TravelPreferences(BigDecimal budget, String currency) {
        updateBudget(budget);
        setCurrency(currency);
    }

    public void updateBudget(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Budget must be greater than zero");
        maximumBudget = amount;
    }

    public void setCurrency(String currency) {
        if (currency == null || !currency.matches("[A-Za-z]{3}")) throw new IllegalArgumentException("Currency must be a 3-letter ISO code, e.g. MAD");
        this.currency = currency.toUpperCase();
    }

    public void addInterest(String value) { addUnique(interests, value); }
    public void removeInterest(String value) { interests.removeIf(i -> i.equalsIgnoreCase(value)); }
    public void addActivity(String value) { addUnique(activities, value); }
    public void removeActivity(String value) { activities.removeIf(a -> a.equalsIgnoreCase(value)); }
    public void addTimeSlot(String value) { addUnique(preferredTimeSlots, value); }
    public void updateTimeSlots(List<String> slots) { preferredTimeSlots.clear(); if (slots != null) slots.forEach(this::addTimeSlot); }

    private static void addUnique(List<String> list, String value) {
        if (value == null || value.isBlank()) return;
        String v = value.trim();
        if (list.stream().noneMatch(x -> x.equalsIgnoreCase(v))) list.add(v);
    }

    public BigDecimal getMaximumBudget() { return maximumBudget; }
    public String getCurrency() { return currency; }
    public List<String> getInterests() { return Collections.unmodifiableList(interests); }
    public List<String> getActivities() { return Collections.unmodifiableList(activities); }
    public List<String> getPreferredTimeSlots() { return Collections.unmodifiableList(preferredTimeSlots); }
}
