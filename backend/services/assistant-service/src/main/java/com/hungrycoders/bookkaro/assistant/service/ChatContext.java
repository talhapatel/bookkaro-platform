package com.hungrycoders.bookkaro.assistant.service;

import java.time.LocalDate;
import java.util.List;

/**
 * Short-term state of one conversation, so the next message can say "2 seats" or "the second one".
 * Stored inside the chat memory (see {@link ChatContextStore}), so it survives restarts and works on any instance.
 *
 * @param listed   the shows we listed last, in the order shown (for "the 2nd one")
 * @param awaiting what we just asked: SEATS ("how many seats?") or SHOW ("which show?"); null = nothing
 */
public record ChatContext(List<ListedShow> listed, String movie, String city, LocalDate date, Integer seats,
                          String category, String awaiting) {

    public static final ChatContext EMPTY = new ChatContext(List.of(), null, null, null, null, null, null);

    public record ListedShow(long showId, String label) {
    }
}
