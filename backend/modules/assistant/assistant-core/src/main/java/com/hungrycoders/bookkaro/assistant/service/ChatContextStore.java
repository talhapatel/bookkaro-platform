package com.hungrycoders.bookkaro.assistant.service;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Keeps {@link ChatContext} as ONE system message in the conversation memory:
 * <pre>
 * Shows already listed in this chat: 1) showId 12 = RRR, PVR, Tue 8 Dec 8:30 PM; 2) ...   &lt;- readable, the LLM sees it
 * #ctx {"listed":[...],"movie":"RRR","seats":2,"awaiting":"SHOW"}                         &lt;- machine state
 * </pre>
 * MessageWindowChatMemory keeps only the newest system message, so there is always exactly one.
 */
@Component
public class ChatContextStore {

    private static final String MARKER = "#ctx ";

    private final ChatMemory memory;
    private final ObjectMapper json;

    ChatContextStore(ChatMemory memory, ObjectMapper json) {
        this.memory = memory;
        this.json = json;
    }

    public ChatContext load(String conversationKey) {
        List<Message> messages = memory.get(conversationKey);
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (!(messages.get(i) instanceof SystemMessage note)) continue;
            for (String line : note.getText().split("\n")) {
                if (line.startsWith(MARKER)) {
                    try {
                        return json.readValue(line.substring(MARKER.length()), ChatContext.class);
                    } catch (RuntimeException e) {
                        return ChatContext.EMPTY;
                    }
                }
            }
        }
        return ChatContext.EMPTY;
    }

    public void save(String conversationKey, ChatContext context) {
        String readable = context.listed().isEmpty() ? "No shows listed yet." : context.listed().stream()
                .map(s -> s.showId() + " = " + s.label())
                .collect(Collectors.joining("; ", "Shows already listed in this chat (showId = show): ", "."));
        memory.add(conversationKey, new SystemMessage(readable + "\n" + MARKER + json.writeValueAsString(context)));
    }

    /** The note without the machine line - what goes into the LLM's system prompt. */
    public static String readablePart(String note) {
        return note.lines().filter(l -> !l.startsWith(MARKER)).collect(Collectors.joining("\n"));
    }
}
