package com.yallahnsafro.model;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Daily opening hours such as "09:00-14:00,19:00-23:30". Ranges that end before they start
 * (e.g. "20:00-02:00") are treated as crossing midnight.
 */
public final class OpeningHours {
    private record Range(LocalTime from, LocalTime to) {
        boolean contains(LocalTime t) {
            if (from.equals(to)) return true;                       // "00:00-00:00" = open all day
            if (from.isBefore(to)) return !t.isBefore(from) && t.isBefore(to);
            return !t.isBefore(from) || t.isBefore(to);              // crosses midnight
        }
    }

    private final String text;
    private final List<Range> ranges;

    private OpeningHours(String text, List<Range> ranges) { this.text = text; this.ranges = ranges; }

    public static OpeningHours parse(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Opening hours are empty");
        List<Range> ranges = new ArrayList<>();
        for (String part : text.split(",")) {
            String[] bounds = part.trim().split("-");
            if (bounds.length != 2) throw new IllegalArgumentException("Invalid opening hours: " + part);
            try {
                ranges.add(new Range(LocalTime.parse(bounds[0].trim()), LocalTime.parse(bounds[1].trim())));
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("Invalid time in opening hours: " + part, e);
            }
        }
        return new OpeningHours(text.trim(), List.copyOf(ranges));
    }

    public boolean isOpenAt(LocalTime time) { return ranges.stream().anyMatch(r -> r.contains(time)); }
    @Override public String toString() { return text; }
}
