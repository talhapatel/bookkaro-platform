package com.hungrycoders.bookkaro.assistant.repository;

import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Chat memory in Postgres, so conversations survive restarts and work across instances.
 *
 * <p>{@code MessageWindowChatMemory} passes the whole window to {@link #saveAll}, so the conversation's rows are
 * replaced in one transaction. Tool-call messages are not stored.
 */
public class JdbcChatMemoryRepository implements ChatMemoryRepository {

    private final JdbcClient db;

    public JdbcChatMemoryRepository(JdbcClient db) {
        this.db = db;
    }

    @Override
    public List<String> findConversationIds() {
        return db.sql("select distinct conversation_id from assistant.chat_message").query(String.class).list();
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        return db.sql("""
                        select message_type, content from assistant.chat_message
                        where conversation_id = :id order by position""")
                .param("id", conversationId)
                .query((rs, n) -> toMessage(rs.getString(1), rs.getString(2)))
                .list();
    }

    @Override
    @Transactional
    public void saveAll(String conversationId, List<Message> messages) {
        deleteByConversationId(conversationId);
        int position = 0;
        for (Message message : messages) {
            MessageType type = message.getMessageType();
            String text = message.getText();
            if (type == MessageType.TOOL || text == null || text.isBlank()) continue;
            db.sql("""
                            insert into assistant.chat_message (conversation_id, position, message_type, content, created_at)
                            values (:id, :pos, :type, :content, current_timestamp)""")
                    .param("id", conversationId).param("pos", position++).param("type", type.name())
                    .param("content", text)
                    .update();
        }
    }

    @Override
    @Transactional
    public void deleteByConversationId(String conversationId) {
        db.sql("delete from assistant.chat_message where conversation_id = :id").param("id", conversationId).update();
    }

    private static Message toMessage(String type, String content) {
        return switch (MessageType.valueOf(type)) {
            case USER -> new UserMessage(content);
            case ASSISTANT -> new AssistantMessage(content);
            case SYSTEM -> new SystemMessage(content);
            case TOOL -> throw new IllegalStateException("Tool messages are never stored");
        };
    }
}
