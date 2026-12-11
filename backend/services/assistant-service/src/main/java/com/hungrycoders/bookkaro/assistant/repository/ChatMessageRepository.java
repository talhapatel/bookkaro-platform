package com.hungrycoders.bookkaro.assistant.repository;

import com.hungrycoders.bookkaro.assistant.entity.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByConversationIdOrderByPosition(String conversationId);

    @Query("select distinct m.conversationId from ChatMessage m")
    List<String> findConversationIds();

    @Modifying
    @Query("delete from ChatMessage m where m.conversationId = :conversationId")
    void deleteByConversationId(String conversationId);
}
