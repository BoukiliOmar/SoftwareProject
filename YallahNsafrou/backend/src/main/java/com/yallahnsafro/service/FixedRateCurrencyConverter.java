package com.yallahnsafro.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Map;

/**
 * Converts with fixed, approximate rates. Converted amounts are therefore estimates;
 * BudgetCalculator labels them ESTIMATE. Replace with a live FX source later.
 */
public class FixedRateCurrencyConverter implements CurrencyConverter {
    /** Units of each currency per 1 USD (approximate; update before release). */
    private static final Map<String, BigDecimal> PER_USD = Map.of(
            "USD", new BigDecimal("1"),
            "EUR", new BigDecimal("0.92"),
            "GBP", new BigDecimal("0.79"),
            "MAD", new BigDecimal("10.0"),
            "CAD", new BigDecimal("1.37"),
            "CHF", new BigDecimal("0.88"),
            "AED", new BigDecimal("3.67"),
            "TRY", new BigDecimal("34.0"),
            "JPY", new BigDecimal("150"));

    @Override public BigDecimal convert(BigDecimal amount, String from, String to) {
        if (from.equalsIgnoreCase(to)) return amount;
        BigDecimal fromRate = rate(from), toRate = rate(to);
        return amount.divide(fromRate, MathContext.DECIMAL64).multiply(toRate, MathContext.DECIMAL64);
    }

    @Override public boolean supports(String currency) { return currency != null && PER_USD.containsKey(currency.toUpperCase()); }

    private static BigDecimal rate(String currency) {
        BigDecimal r = currency == null ? null : PER_USD.get(currency.toUpperCase());
        if (r == null) throw new IllegalArgumentException("Unsupported currency: " + currency);
        return r;
    }
}
