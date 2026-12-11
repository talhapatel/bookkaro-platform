package com.hungrycoders.bookkaro.assistant.repository;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface PendingActionRepository extends JpaRepository<PendingAction, UUID> {

    /** Only the owner can see an action: someone else's id simply "does not exist". */
    Optional<PendingAction> findByIdAndUserId(UUID id, long userId);

    /** The newest open action of a conversation: what a typed "yes" refers to. */
    Optional<PendingAction> findFirstByConversationKeyAndStatusOrderByCreatedAtDesc(String conversationKey, Status status);

    /**
     * Moves the action to a new status only if it is still in {@code from}.
     * A double click or two tabs confirming at once: exactly one update returns 1.
     */
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("update PendingAction a set a.status = :to, a.result = :result where a.id = :id and a.status = :from")
    int changeStatus(UUID id, Status from, Status to, String result);
}
