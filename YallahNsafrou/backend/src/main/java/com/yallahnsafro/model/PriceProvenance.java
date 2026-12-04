package com.yallahnsafro.model;

/** Where a price comes from. Every displayed price must carry one of these labels (FR9). */
public enum PriceProvenance {
    LIVE("Live"), ESTIMATE("Estimate"), SAMPLE("Sample"), USER_ENTERED("User-entered");

    private final String label;
    PriceProvenance(String label) { this.label = label; }
    public String label() { return label; }
}
