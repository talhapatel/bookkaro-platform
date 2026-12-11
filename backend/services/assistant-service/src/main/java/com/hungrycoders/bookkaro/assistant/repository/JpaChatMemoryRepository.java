package com.hungrycoders.bookkaro.assistant.repository;

import com.hungrycoders.bookkaro.assistant.entity.ChatMessage;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/**
 * Spring AI's chat memory, saved in Postgres with JPA, so conversations survive restarts.
 * Spring AI always passes the whole recent conversation to {@link #saveAll}, so we replace its rows.
 * Tool messages are not saved.
 */
@Component
public class JpaChatMemoryRepository implements ChatMemoryRepository {

    private final ChatMessageRepository messages;
    private final Clock clock;

    JpaChatMemoryRepository(ChatMessageRepository messages, Clock clock) {
        this.messages = messages;
        this.clock = clock;
    }

    @Override
    public List<String> findConversationIds() {
        return messages.findConversationIds();
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        return messages.findByConversationIdOrderByPosition(conversationId).stream()
                .map(JpaChatMemoryRepository::toMessage)
                .toList();
    }

    @Override
    @Transactional
    public void saveAll(String conversationId, List<Message> conversation) {
        messages.deleteByConversationId(conversationId);
        int position = 0;
        for (Message message : conversation) {
            if (message.getMessageType() == MessageType.TOOL || message.getText() == null || message.getText().isBlank()) {
                continue;
            }
            messages.save(new ChatMessage(conversationId, position++, message.getMessageType().name(),
                    message.getText(), clock.instant()));
        }
    }

    @Override
    @Transactional
    public void deleteByConversationId(String conversationId) {
        messages.deleteByConversationId(conversationId);
    }

    private static Message toMessage(ChatMessage saved) {
        return switch (MessageType.valueOf(saved.messageType())) {
            case USER -> new UserMessage(saved.content());
            case ASSISTANT -> new AssistantMessage(saved.content());
            case SYSTEM -> new SystemMessage(saved.content());
            case TOOL -> throw new IllegalStateException("Tool messages are never saved");
        };
    }
}
