package com.hungrycoders.bookkaro.assistant.repository;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Status;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Type;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Actions waiting for the user's confirmation. Stored in Postgres, so a click can reach any app instance. */
@Component
public class PendingActionStore {

    private final PendingActionRepository repository;
    private final Clock clock;

    PendingActionStore(PendingActionRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public PendingAction create(long userId, String conversationKey, Type type, long bookingId, String summary,
                                Instant expiresAt) {
        return repository.save(new PendingAction(UUID.randomUUID(), userId, conversationKey, type, bookingId, summary,
                Status.PENDING, null, expiresAt, clock.instant()));
    }

    public Optional<PendingAction> findOwned(UUID id, long userId) {
        return repository.findByIdAndUserId(id, userId);
    }

    public Optional<PendingAction> latestPending(String conversationKey) {
        return repository.findFirstByConversationKeyAndStatusOrderByCreatedAtDesc(conversationKey, Status.PENDING);
    }

    /** @return true if this call moved the action (false: someone else already did) */
    public boolean transition(UUID id, Status from, Status to, String result) {
        return repository.changeStatus(id, from, to, result) == 1;
    }
}
