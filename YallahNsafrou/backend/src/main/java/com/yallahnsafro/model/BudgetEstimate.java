package com.yallahnsafro.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Total trip cost with a per-category breakdown (FR6). */
public class BudgetEstimate {
    private final String estimateId, currency;
    private BigDecimal totalAmount = BigDecimal.ZERO;
    private final LocalDateTime calculatedAt = LocalDateTime.now();
    private final Map<ItemCategory, BigDecimal> categoryTotals = new EnumMap<>(ItemCategory.class);
    private final Set<PriceProvenance> provenances = EnumSet.noneOf(PriceProvenance.class);

    public BudgetEstimate(String id, String currency) { estimateId = id; this.currency = currency; }

    public void add(ItemCategory category, BigDecimal amount, PriceProvenance provenance) {
        if (amount.signum() < 0) throw new IllegalArgumentException("Amounts cannot be negative");
        categoryTotals.merge(category, amount, BigDecimal::add);
        totalAmount = totalAmount.add(amount);
        provenances.add(provenance);
    }

    public BigDecimal categoryTotal(ItemCategory category) { return categoryTotals.getOrDefault(category, BigDecimal.ZERO); }
    public boolean isWithinBudget(BigDecimal limit) { return totalAmount.compareTo(limit) <= 0; }
    public BigDecimal remaining(BigDecimal limit) { return limit.subtract(totalAmount); }

    /** Acceptance criterion: category totals add up to the grand total. */
    public boolean validateTotal() {
        return categoryTotals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(totalAmount) == 0;
    }

    /** True when every amount came from a live provider; otherwise the UI must say "estimate". */
    public boolean isFullyLive() { return !provenances.isEmpty() && provenances.equals(EnumSet.of(PriceProvenance.LIVE)); }

    public String getEstimateId() { return estimateId; }
    public String getCurrency() { return currency; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public LocalDateTime getCalculatedAt() { return calculatedAt; }
    public Map<ItemCategory, BigDecimal> getCategoryTotals() { return Collections.unmodifiableMap(categoryTotals); }
    public Set<PriceProvenance> getProvenances() { return Collections.unmodifiableSet(provenances); }
}
