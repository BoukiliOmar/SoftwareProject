package com.yallahnsafro.provider;

import com.yallahnsafro.model.ActivityOption;
import com.yallahnsafro.model.FlightOption;
import com.yallahnsafro.model.HotelOption;
import com.yallahnsafro.model.PriceInfo;
import com.yallahnsafro.model.PriceProvenance;
import com.yallahnsafro.model.PricingUnit;
import com.yallahnsafro.model.RestaurantOption;
import com.yallahnsafro.service.CurrencyConverter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Fallback data used when a live provider is not configured or fails (FR10, NFR7).
 * Every price is labeled SAMPLE so it is never mistaken for a real quote.
 * Base amounts are in MAD and converted to the trip currency.
 */
public class SampleDataProvider implements FlightProvider, HotelProvider, PlacesProvider {
    /** Sample data needs no key. */
    @Override public void checkKey() {}

    private static final String BASE_CURRENCY = "MAD";
    private final CurrencyConverter converter;

    public SampleDataProvider(CurrencyConverter converter) { this.converter = converter; }

    @Override public String name() { return "Sample data"; }

    @Override public List<FlightOption> searchFlights(SearchCriteria c) {
        List<FlightOption> flights = new ArrayList<>();
        flights.add(flight("SF1", "Sample economy flight", "2400", c, 0));
        flights.add(flight("SF2", "Sample direct flight", "3100", c, 0));
        return flights;
    }

    private FlightOption flight(String id, String name, String madAmount, SearchCriteria c, int stops) {
        FlightOption f = new FlightOption(id, name, c.originAirport(), c.destinationAirport(), price(madAmount, PricingUnit.PER_PERSON, c));
        f.setFlightDetails("Sample airline", null, c.startDate().atTime(9, 0), c.startDate().atTime(12, 0));
        f.setReturnDetails(c.endDate().atTime(18, 0), c.endDate().atTime(21, 0));
        f.setStops(stops);
        f.setProviderLink(ProviderLinks.flightSearch(c));
        return f;
    }

    @Override public List<HotelOption> searchHotels(SearchCriteria c) {
        List<HotelOption> hotels = new ArrayList<>();
        hotels.add(hotel("SH1", "Sample budget hotel", "450", 3f, c));
        hotels.add(hotel("SH2", "Sample city-centre hotel", "900", 4f, c));
        return hotels;
    }

    private HotelOption hotel(String id, String name, String madPerRoomNight, float stars, SearchCriteria c) {
        BigDecimal perNightAllRooms = new BigDecimal(madPerRoomNight).multiply(BigDecimal.valueOf(c.rooms()));
        HotelOption h = new HotelOption(id, name, c.destinationCity() + " centre", price(perNightAllRooms.toPlainString(), PricingUnit.PER_NIGHT, c));
        h.setStay(c.startDate(), c.endDate().isAfter(c.startDate()) ? c.endDate() : c.startDate().plusDays(1));
        h.setStarRating(stars);
        h.setProviderLink(ProviderLinks.hotelSearch(name, c));
        return h;
    }

    @Override public List<RestaurantOption> searchRestaurants(SearchCriteria c) {
        List<RestaurantOption> list = new ArrayList<>();
        String[][] rows = {
                {"SR1", "Sample local cuisine restaurant", "Local", "150", "12:00-15:00,19:00-23:00"},
                {"SR2", "Sample street-food market", "Street food", "70", "11:00-22:00"},
                {"SR3", "Sample cafe", "Cafe", "60", "08:00-18:00"},
        };
        for (String[] r : rows) {
            RestaurantOption o = new RestaurantOption(r[0], r[1], r[2], c.destinationCity(), price(r[3], PricingUnit.PER_PERSON, c));
            o.setOpeningHours(r[4]);
            o.setProviderLink(ProviderLinks.mapsSearch(r[1], c.destinationCity()));
            list.add(o);
        }
        return list;
    }

    @Override public List<ActivityOption> searchActivities(SearchCriteria c) {
        List<ActivityOption> list = new ArrayList<>();
        String[][] rows = {
                {"SA1", "Sample history museum", "Culture", "100", "120", "09:00-18:00"},
                {"SA2", "Sample old-town walking tour", "History", "0", "150", "09:00-20:00"},
                {"SA3", "Sample city park", "Nature", "0", "90", "07:00-21:00"},
                {"SA4", "Sample food tasting tour", "Food", "250", "180", "10:00-22:00"},
                {"SA5", "Sample shopping district", "Shopping", "0", "120", "10:00-21:00"},
                {"SA6", "Sample art gallery", "Art", "80", "90", "10:00-19:00"},
        };
        for (String[] r : rows) {
            ActivityOption a = new ActivityOption(r[0], r[1], r[2], c.destinationCity(), price(r[3], PricingUnit.PER_PERSON, c));
            a.setDurationMinutes(Integer.parseInt(r[4]));
            a.setOpeningHours(r[5]);
            a.setProviderLink(ProviderLinks.mapsSearch(r[1], c.destinationCity()));
            list.add(a);
        }
        return list;
    }

    private PriceInfo price(String madAmount, PricingUnit unit, SearchCriteria c) {
        BigDecimal amount = converter.convert(new BigDecimal(madAmount), BASE_CURRENCY, c.currency()).setScale(2, RoundingMode.HALF_UP);
        return PriceInfo.builder(amount, c.currency(), PriceProvenance.SAMPLE).unit(unit).build();
    }
}
