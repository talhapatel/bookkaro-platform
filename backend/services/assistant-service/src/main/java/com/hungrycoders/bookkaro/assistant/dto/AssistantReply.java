package com.hungrycoders.bookkaro.assistant.dto;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.ShowOption;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One assistant answer: text for humans + structured data the UI turns into buttons.
 *
 * @param mode     "ai" (the model answered), "action" (a yes/no confirmation ran, no model) or "off" (no model configured)
 * @param sources  policy sections used for the answer (citations build trust and help debugging)
 * @param shows    shows the tools found -> UI renders "Select seats" buttons
 * @param actions  things the AI prepared -> UI renders "Confirm" / "Cancel" buttons (human in the loop)
 */
public record AssistantReply(String conversationId, String answer, String mode, List<String> sources,
                             List<ShowOption> shows, List<ActionCard> actions, List<String> toolsUsed) {

    /** A reply that is only text, e.g. "the AI is off". */
    public static AssistantReply text(String conversationId, String answer, String mode, List<String> toolsUsed) {
        return new AssistantReply(conversationId, answer, mode, List.of(), List.of(), List.of(), toolsUsed);
    }

    public record ActionCard(UUID id, String type, String summary, String confirmLabel, String rejectLabel,
                             long bookingId, Instant expiresAt) {

        public static ActionCard from(PendingAction a) {
            return new ActionCard(a.id(), a.type().name(), a.summary(), a.confirmLabel(), a.rejectLabel(),
                    a.bookingId(), a.expiresAt());
        }
    }
}
