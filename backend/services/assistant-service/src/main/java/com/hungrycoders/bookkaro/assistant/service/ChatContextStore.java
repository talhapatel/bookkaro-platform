package com.hungrycoders.bookkaro.assistant.service;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Remembers which shows the assistant listed, so the next message can say "the second one".
 * Tool results are not kept in chat memory, so we save a one-line note as a system message instead.
 */
@Component
public class ChatContextStore {

    private final ChatMemory memory;

    ChatContextStore(ChatMemory memory) {
        this.memory = memory;
    }

    public void saveListedShows(String conversationKey, List<ListedShow> shows) {
        String note = shows.stream()
                .map(s -> s.showId() + " = " + s.label())
                .collect(Collectors.joining("; ", "Shows already listed in this chat (showId = show): ", "."));
        memory.add(conversationKey, new SystemMessage(note));
    }

    public record ListedShow(long showId, String label) {
    }
}
