package com.yallahnsafro.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * An amount of money with its provenance label (FR9).
 * Immutable: create a new PriceInfo when the price changes.
 */
public final class PriceInfo {
    /** Live prices older than this are considered stale and should be refreshed. */
    public static final Duration STALE_AFTER = Duration.ofHours(24);

    private final BigDecimal amount;
    private final String currency;
    private final PriceProvenance provenance;
    private final PricingUnit unit;
    private final LocalDateTime retrievedAt;   // required for LIVE prices
    private final String provider;             // required for LIVE prices
    private final BigDecimal minimum;          // optional range, e.g. for estimates
    private final BigDecimal maximum;

    private PriceInfo(Builder b) {
        if (b.amount == null || b.amount.signum() < 0) throw new IllegalArgumentException("Price must be non-negative");
        if (b.currency == null || b.currency.isBlank()) throw new IllegalArgumentException("Currency is required");
        this.amount = b.amount;
        this.currency = b.currency.toUpperCase();
        this.provenance = Objects.requireNonNull(b.provenance, "Every price needs a provenance label");
        this.unit = Objects.requireNonNull(b.unit, "Pricing unit is required");
        if (provenance == PriceProvenance.LIVE) {
            if (b.retrievedAt == null) throw new IllegalArgumentException("Live prices need a retrieval time");
            if (b.provider == null || b.provider.isBlank()) throw new IllegalArgumentException("Live prices need a provider name");
        }
        if (b.minimum != null && b.maximum != null && b.minimum.compareTo(b.maximum) > 0)
            throw new IllegalArgumentException("Price range minimum is greater than maximum");
        this.retrievedAt = b.retrievedAt;
        this.provider = b.provider;
        this.minimum = b.minimum;
        this.maximum = b.maximum;
    }

    public static Builder builder(BigDecimal amount, String currency, PriceProvenance provenance) {
        return new Builder(amount, currency, provenance);
    }

    /** Shortcut for a non-live price billed per person. */
    public static PriceInfo of(String amount, String currency, PriceProvenance provenance, PricingUnit unit) {
        return builder(new BigDecimal(amount), currency, provenance).unit(unit).build();
    }

    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public PriceProvenance getProvenance() { return provenance; }
    public PricingUnit getUnit() { return unit; }
    public LocalDateTime getRetrievedAt() { return retrievedAt; }
    public String getProvider() { return provider; }
    public BigDecimal getMinimum() { return minimum; }
    public BigDecimal getMaximum() { return maximum; }

    public boolean isLive() { return provenance == PriceProvenance.LIVE; }

    /** A label is valid when it exists and, for live prices, comes with a retrieval time. */
    public boolean hasValidLabel() { return provenance != null && (!isLive() || retrievedAt != null); }

    public boolean isStale() { return isStale(LocalDateTime.now()); }

    public boolean isStale(LocalDateTime now) {
        return isLive() && retrievedAt.isBefore(now.minus(STALE_AFTER));
    }

    /** Text shown next to the price in the UI, e.g. "Live · Duffel · 2026-12-01 10:15". */
    public String displayLabel() {
        if (!isLive()) return provenance.label();
        return provenance.label() + " · " + provider + " · " + retrievedAt.withSecond(0).withNano(0).toString().replace('T', ' ');
    }

    @Override public String toString() { return amount + " " + currency + " (" + displayLabel() + ")"; }

    public static final class Builder {
        private final BigDecimal amount;
        private final String currency;
        private final PriceProvenance provenance;
        private PricingUnit unit = PricingUnit.PER_PERSON;
        private LocalDateTime retrievedAt;
        private String provider;
        private BigDecimal minimum, maximum;

        private Builder(BigDecimal amount, String currency, PriceProvenance provenance) {
            this.amount = amount; this.currency = currency; this.provenance = provenance;
        }
        public Builder unit(PricingUnit unit) { this.unit = unit; return this; }
        public Builder retrievedAt(LocalDateTime time) { this.retrievedAt = time; return this; }
        public Builder provider(String provider) { this.provider = provider; return this; }
        public Builder range(BigDecimal min, BigDecimal max) { this.minimum = min; this.maximum = max; return this; }
        public PriceInfo build() { return new PriceInfo(this); }
    }
}
