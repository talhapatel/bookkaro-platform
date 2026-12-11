package com.hungrycoders.bookkaro.assistant.dto;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Parsed user intent, from {@code IntentParser} or from the LLM (structured output).
 *
 * @param pick     1-based position in the last listed shows ("the 2nd one")
 * @param timeFrom / timeTo  time window, e.g. "evening" is 17:00-21:00
 */
public record ChatIntent(Type type, String movie, String genre, String language, String city, LocalDate date,
                         LocalTime timeFrom, LocalTime timeTo, Integer seats, String category, Integer pick,
                         String bookingRef) {

    public enum Type {
        FIND_SHOWS,    // "what can I watch tonight", "comedy movies", "RRR tomorrow"
        BOOK,          // "book 2 seats for RRR"
        MY_BOOKINGS,   // "show my bookings"
        CANCEL,        // "cancel my latest booking"
        POLICY,        // "refund if I cancel 5 hours before?"
        GREETING,      // "hi"
        ANSWER,        // a bare reply ("2", "the first one") to our last question
        UNKNOWN
    }

    public static ChatIntent of(Type type) {
        return new ChatIntent(type, null, null, null, null, null, null, null, null, null, null, null);
    }

    public ChatIntent withType(Type newType) {
        return new ChatIntent(newType, movie, genre, language, city, date, timeFrom, timeTo, seats, category, pick, bookingRef);
    }

    /** Fills missing fields from another intent (e.g. the LLM's). */
    public ChatIntent orElse(ChatIntent other) {
        if (other == null) return this;
        return new ChatIntent(type == Type.UNKNOWN ? other.type : type, first(movie, other.movie), first(genre, other.genre),
                first(language, other.language), first(city, other.city), first(date, other.date),
                first(timeFrom, other.timeFrom), first(timeTo, other.timeTo), first(seats, other.seats),
                first(category, other.category), first(pick, other.pick), first(bookingRef, other.bookingRef));
    }

    private static <T> T first(T a, T b) {
        return a != null ? a : b;
    }
}
