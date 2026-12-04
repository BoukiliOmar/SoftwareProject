package com.yallahnsafro.model;

import java.util.Objects;

/** Something the traveler can pick: a flight, hotel, restaurant or activity. */
public abstract class TravelOption {
    private final String optionId;
    private final String name;
    private final String location;
    private String providerLink;
    private PriceInfo price;

    protected TravelOption(String optionId, String name, String location, PriceInfo price) {
        if (optionId == null || optionId.isBlank()) throw new IllegalArgumentException("Option id is required");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Option name is required");
        this.optionId = optionId;
        this.name = name;
        this.location = location;
        this.price = price;
    }

    public String getOptionId() { return optionId; }
    public String getName() { return name; }
    /** Address or place description. Subclasses do not duplicate it. */
    public String getLocation() { return location; }
    public String getProviderLink() { return providerLink; }

    /** Outbound link to the provider (FR8). Only http(s) links are accepted. */
    public void setProviderLink(String link) {
        if (link != null && !(link.startsWith("https://") || link.startsWith("http://")))
            throw new IllegalArgumentException("Provider link must be an http(s) URL");
        this.providerLink = link;
    }

    public PriceInfo getPrice() { return price; }
    public void setPrice(PriceInfo price) { this.price = price; }
    public abstract ItemCategory getCategory();

    @Override public boolean equals(Object o) {
        return o instanceof TravelOption other && optionId.equals(other.optionId);
    }
    @Override public int hashCode() { return Objects.hash(optionId); }
    @Override public String toString() { return getCategory() + " " + name + (price == null ? "" : " - " + price); }
}
