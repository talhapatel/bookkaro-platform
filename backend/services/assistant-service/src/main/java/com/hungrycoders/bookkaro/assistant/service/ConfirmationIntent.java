package com.hungrycoders.bookkaro.assistant.service;

import java.util.Locale;
import java.util.Set;

/**
 * Detects a plain yes/no reply to the open confirmation. Rule-based, not LLM-based, so approving a payment
 * is deterministic. Only short exact answers match; "cancel my booking for Sunday" is a new request.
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
