package com.hungrycoders.bookkaro.assistant.service;

import java.util.Locale;
import java.util.Set;

/**
 * Is a chat message a plain "yes" or "no" to the open confirmation card?
 *
 * <p>Deliberately NOT decided by the LLM: approving a payment must be deterministic. Only short, exact
 * answers count - "cancel my booking for Sunday" is a new request, not a "no".
 */
enum ConfirmationIntent {
    YES, NO, NONE;

    private static final Set<String> YES_WORDS = Set.of("yes", "y", "yes please", "confirm", "confirm it", "pay",
            "pay now", "go ahead", "ok", "okay", "sure", "do it", "book it", "haan", "ha", "yes confirm");
    private static final Set<String> NO_WORDS = Set.of("no", "n", "nope", "no thanks", "dont", "don't", "stop",
            "release", "release seats", "nahi", "keep it");

    static ConfirmationIntent of(String message) {
        String text = message.toLowerCase(Locale.ROOT).replaceAll("[^a-z' ]", "").trim().replaceAll("\\s+", " ");
        if (YES_WORDS.contains(text)) return YES;
        if (NO_WORDS.contains(text)) return NO;
        return NONE;
    }
}
