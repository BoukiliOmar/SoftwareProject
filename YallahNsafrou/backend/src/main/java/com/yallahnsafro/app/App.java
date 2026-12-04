package com.yallahnsafro.app;

import com.yallahnsafro.model.BudgetEstimate;
import com.yallahnsafro.model.ItemCategory;
import com.yallahnsafro.model.ItineraryDay;
import com.yallahnsafro.model.ItineraryItem;
import com.yallahnsafro.model.PriceInfo;
import com.yallahnsafro.model.TravelPreferences;
import com.yallahnsafro.model.TripPlan;
import com.yallahnsafro.provider.SearchCriteria;
import com.yallahnsafro.repository.InMemoryTripPlanRepository;
import com.yallahnsafro.repository.TripPlanRepository;
import com.yallahnsafro.service.BudgetCalculator;
import com.yallahnsafro.service.CurrencyConverter;
import com.yallahnsafro.service.FixedRateCurrencyConverter;
import com.yallahnsafro.service.ItineraryPlanner;
import com.yallahnsafro.service.SearchEngine;
import com.yallahnsafro.service.SearchResult;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Command-line demo: plan a Rabat -> Paris trip with live data if keys are set, sample data otherwise. */
public class App {
    public static void main(String[] args) {
        CurrencyConverter converter = new FixedRateCurrencyConverter();
        TravelPreferences preferences = new TravelPreferences(new BigDecimal("15000"), "MAD");
        preferences.addInterest("Culture");
        preferences.addInterest("Food");

        LocalDate start = LocalDate.now().plusMonths(2);
        TripPlan trip = TripPlan.ofDuration("T1", "Paris", "Rabat", start, 4, 2, preferences);
        trip.requireFutureStart(LocalDate.now());

        SearchEngine search = ProviderConfig.searchEngine(System.getenv(), converter);
        SearchResult options = search.search(SearchCriteria.fromTrip(trip, "RBA", "CDG", "FR", "MA"));
        options.warnings().forEach(w -> System.out.println("! " + w));
        System.out.println("Sources: " + options.sources());

        new ItineraryPlanner().generateItinerary(trip, options);
        BudgetEstimate budget = new BudgetCalculator(converter).calculateBudget(trip);

        System.out.printf("%n%s -> %s, %d days, %d travelers%n", trip.getDepartureCity(), trip.getDestination(),
                trip.numberOfDays(), trip.getNumberOfTravelers());
        for (ItineraryDay day : trip.getItinerary().getDays()) {
            System.out.println("Day " + day.getDayNumber() + " (" + day.getDate() + ")");
            for (ItineraryItem item : day.getItems()) {
                PriceInfo p = item.effectivePrice();
                System.out.printf("  %-5s %-45s %s%n", item.getStartTime() == null ? "" : item.getStartTime(), item.getTitle(),
                        p == null ? "" : (item.isCountedInBudget() ? p.toString() : "(included above)"));
            }
        }
        System.out.println("\nBudget (" + budget.getCurrency() + ")");
        for (ItemCategory c : ItemCategory.values())
            if (budget.categoryTotal(c).signum() > 0) System.out.printf("  %-11s %10s%n", c, budget.categoryTotal(c));
        System.out.printf("  %-11s %10s  (labels: %s)%n", "TOTAL", budget.getTotalAmount(), budget.getProvenances());
        System.out.println("Within budget: " + budget.isWithinBudget(preferences.getMaximumBudget())
                + " | totals consistent: " + budget.validateTotal());

        TripPlanRepository repository = new InMemoryTripPlanRepository();
        repository.save(trip);
        System.out.println("Saved and reloaded: " + repository.load("T1").isPresent());
    }
}
