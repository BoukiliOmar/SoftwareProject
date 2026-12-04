package com.yallahnsafro.service;

import com.yallahnsafro.model.ActivityOption;
import com.yallahnsafro.model.FlightOption;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.model.Itinerary;
import com.yallahnsafro.model.ItineraryDay;
import com.yallahnsafro.model.ItineraryItem;
import com.yallahnsafro.model.RestaurantOption;
import com.yallahnsafro.model.TravelOption;
import com.yallahnsafro.model.TripPlan;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Rule-based itinerary generator (FR3). Also the fallback when the external AI service is unavailable.
 * <ul>
 *   <li>Day 1: outbound flight, hotel check-in, dinner.</li>
 *   <li>Full days: morning activity, lunch, afternoon activity, dinner.</li>
 *   <li>Last day: morning activity, lunch, return flight.</li>
 * </ul>
 * Activities matching the traveler's interests come first; nothing is repeated until all options were used.
 */
public class ItineraryPlanner {
    static final LocalTime MORNING = LocalTime.of(10, 0), LUNCH = LocalTime.of(13, 0),
            AFTERNOON = LocalTime.of(15, 30), DINNER = LocalTime.of(20, 0);

    /** The options picked for a plan before they are placed into days. */
    public record Selection(FlightOption flight, HotelOption hotel, List<ActivityOption> activities, List<RestaurantOption> restaurants) {}

    public Selection selectOptions(TripPlan plan, SearchResult options) {
        FlightOption flight = options.flights().stream().min(Comparator.comparing(f -> f.getPrice().getAmount())).orElse(null);
        HotelOption hotel = plan.numberOfNights() == 0 ? null
                : options.hotels().stream().min(Comparator.comparing(h -> h.getPrice().getAmount())).orElse(null);

        List<String> interests = plan.getPreferences().getInterests();
        List<ActivityOption> activities = new ArrayList<>(options.activities());
        activities.sort(Comparator.comparing((ActivityOption a) -> interests.stream().noneMatch(a::matchesInterest))
                .thenComparing(a -> a.getPrice() == null ? java.math.BigDecimal.ZERO : a.getPrice().getAmount()));
        List<RestaurantOption> restaurants = new ArrayList<>(options.restaurants());
        restaurants.sort(Comparator.comparing(r -> r.getPrice() == null ? java.math.BigDecimal.ZERO : r.getPrice().getAmount()));
        return new Selection(flight, hotel, activities, restaurants);
    }

    public Itinerary generateItinerary(TripPlan plan, SearchResult options) {
        Selection s = selectOptions(plan, options);
        Itinerary itinerary = new Itinerary(UUID.randomUUID().toString());
        Rotation<ActivityOption> activities = new Rotation<>(s.activities());
        Rotation<RestaurantOption> restaurants = new Rotation<>(s.restaurants());
        int dayCount = plan.numberOfDays();

        for (int i = 0; i < dayCount; i++) {
            LocalDate date = plan.getStartDate().plusDays(i);
            ItineraryDay day = new ItineraryDay(i + 1, date);
            boolean first = i == 0, last = i == dayCount - 1;

            if (first) {
                if (s.flight() != null) day.addItem(flightItem(s.flight(), plan, true));
                if (s.hotel() != null) day.addItem(item("Check in: " + s.hotel().getName(), s.hotel(), LocalTime.of(15, 0)));
            } else {
                addActivity(day, activities, MORNING);
            }
            if (!first || dayCount == 1) addMeal(day, restaurants, LUNCH, "Lunch");
            if (!first && !last) addActivity(day, activities, AFTERNOON);
            if (last && s.flight() != null) day.addItem(flightItem(s.flight(), plan, false));
            if (!last) addMeal(day, restaurants, DINNER, "Dinner");
            itinerary.addDay(day);
        }
        plan.setItinerary(itinerary);
        return itinerary;
    }

    /** Regenerates after the traveler edits preferences (old itinerary is replaced). */
    public Itinerary regenerateAfterPreferencesEdit(TripPlan plan, SearchResult options) {
        return generateItinerary(plan, options);
    }

    private static ItineraryItem flightItem(FlightOption flight, TripPlan plan, boolean outbound) {
        String title = outbound
                ? "Flight " + flight.getOrigin() + " -> " + flight.getDestination()
                : "Return flight " + flight.getDestination() + " -> " + flight.getOrigin();
        ItineraryItem item = item(title, flight, null);
        if (outbound && flight.getDepartureAt() != null && flight.getDepartureAt().toLocalDate().equals(plan.getStartDate()))
            item.setTimes(flight.getDepartureAt().toLocalTime(), sameDayOrNull(flight.getDepartureAt().toLocalTime(), flight.getArrivalAt()));
        if (!outbound && flight.getReturnDepartureAt() != null)
            item.setTimes(flight.getReturnDepartureAt().toLocalTime(), sameDayOrNull(flight.getReturnDepartureAt().toLocalTime(), flight.getReturnArrivalAt()));
        // The fare covers the round trip, so it is counted once on the outbound item.
        item.setCountedInBudget(outbound);
        return item;
    }

    private static LocalTime sameDayOrNull(LocalTime start, java.time.LocalDateTime end) {
        return end == null || end.toLocalTime().isBefore(start) ? null : end.toLocalTime();
    }

    private static void addActivity(ItineraryDay day, Rotation<ActivityOption> activities, LocalTime at) {
        ActivityOption a = activities.next(x -> x.isAvailableAt(at));
        if (a == null) return;
        ItineraryItem item = item(a.getName(), a, at);
        if (a.getDurationMinutes() != null) item.setTimes(at, endOrNull(at, a.getDurationMinutes()));
        day.addItem(item);
    }

    private static void addMeal(ItineraryDay day, Rotation<RestaurantOption> restaurants, LocalTime at, String label) {
        RestaurantOption r = restaurants.next(x -> x.isOpenAt(at));
        if (r != null) day.addItem(item(label + ": " + r.getName(), r, at));
    }

    private static LocalTime endOrNull(LocalTime start, int minutes) {
        LocalTime end = start.plusMinutes(minutes);
        return end.isBefore(start) ? null : end;
    }

    private static ItineraryItem item(String title, TravelOption option, LocalTime start) {
        ItineraryItem item = new ItineraryItem(UUID.randomUUID().toString(), title);
        item.setOption(option);
        if (start != null) item.setTimes(start, null);
        return item;
    }

    /** Hands out options in order, avoiding repeats until every option has been used once. */
    static final class Rotation<T> {
        private final List<T> options;
        private final List<T> unused;

        Rotation(List<T> options) { this.options = options; this.unused = new ArrayList<>(options); }

        T next(Predicate<T> fits) {
            if (options.isEmpty()) return null;
            for (T o : unused) if (fits.test(o)) { unused.remove(o); return o; }
            unused.clear();
            unused.addAll(options);
            for (T o : unused) if (fits.test(o)) { unused.remove(o); return o; }
            return null;
        }
    }
}
