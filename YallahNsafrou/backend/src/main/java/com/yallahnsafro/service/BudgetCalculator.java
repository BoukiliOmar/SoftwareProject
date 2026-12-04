package com.yallahnsafro.service;

import com.yallahnsafro.model.BudgetEstimate;
import com.yallahnsafro.model.ItineraryItem;
import com.yallahnsafro.model.PriceInfo;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.TripPlan;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Computes the trip budget (FR6). Each price is scaled by its unit:
 * PER_PERSON × travelers, PER_NIGHT × nights, PER_GROUP × 1. Prices in another currency are
 * converted, and the converted amount is counted as an ESTIMATE.
 */
public class BudgetCalculator {
    private final CurrencyConverter converter;

    public BudgetCalculator(CurrencyConverter converter) { this.converter = converter; }

    public BudgetEstimate calculateBudget(TripPlan plan) {
        if (plan.getItinerary() == null) throw new IllegalStateException("Generate an itinerary before calculating the budget");
        String currency = plan.getPreferences().getCurrency();
        BudgetEstimate result = new BudgetEstimate(UUID.randomUUID().toString(), currency);
        for (ItineraryItem item : plan.getItinerary().allItems()) {
            if (!item.isCountedInBudget()) continue;
            PriceInfo price = item.effectivePrice();
            if (price == null) continue;
            if (!price.hasValidLabel()) throw new IllegalStateException("Price of '" + item.getTitle() + "' has no valid provenance label");
            BigDecimal amount = price.getAmount().multiply(BigDecimal.valueOf(multiplier(price, plan)));
            PriceProvenance provenance = price.getProvenance();
            if (!price.getCurrency().equals(currency)) {
                amount = converter.convert(amount, price.getCurrency(), currency);
                if (provenance == PriceProvenance.LIVE) provenance = PriceProvenance.ESTIMATE;
            }
            result.add(item.category(), amount.setScale(2, RoundingMode.HALF_UP), provenance);
        }
        plan.setBudgetEstimate(result);
        return result;
    }

    static int multiplier(PriceInfo price, TripPlan plan) {
        return switch (price.getUnit()) {
            case PER_PERSON -> plan.getNumberOfTravelers();
            case PER_NIGHT -> Math.max(1, plan.numberOfNights());
            case PER_GROUP -> 1;
        };
    }
}
