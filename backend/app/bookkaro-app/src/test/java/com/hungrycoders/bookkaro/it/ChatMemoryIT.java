package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.assistant.repository.JdbcChatMemoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Conversation memory survives restarts and is shared by all instances because it lives in Postgres. */
class ChatMemoryIT extends IntegrationTest {

    @Autowired
    JdbcClient db;

    @Test
    void storesReplacesAndDeletesAConversation() {
        var repository = new JdbcChatMemoryRepository(db);
        String id = "42:" + java.util.UUID.randomUUID();

        repository.saveAll(id, List.of(new UserMessage("Shows in Pune?"), new AssistantMessage("RRR at 8:30 PM")));
        List<Message> loaded = repository.findByConversationId(id);
        assertThat(loaded).extracting(Message::getText).containsExactly("Shows in Pune?", "RRR at 8:30 PM");
        assertThat(loaded.get(0)).isInstanceOf(UserMessage.class);
        assertThat(repository.findConversationIds()).contains(id);

        // MessageWindowChatMemory always saves the full window -> rows are replaced, not appended
        repository.saveAll(id, List.of(new UserMessage("only this")));
        assertThat(repository.findByConversationId(id)).hasSize(1);

        repository.deleteByConversationId(id);
        assertThat(repository.findByConversationId(id)).isEmpty();
    }
}
