package com.hungrycoders.bookkaro.assistant.repository;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Status;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Type;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Pending actions live in Postgres, so a click can land on ANY app instance (no sticky sessions). */
@Repository
public class PendingActionStore {

    private final JdbcClient db;
    private final Clock clock;

    PendingActionStore(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public PendingAction create(long userId, String conversationKey, Type type, long bookingId, String summary,
                                Instant expiresAt) {
        var action = new PendingAction(UUID.randomUUID(), userId, conversationKey, type, bookingId, summary,
                Status.PENDING, null, expiresAt, clock.instant());
        db.sql("""
                        insert into assistant.pending_action
                            (id, user_id, conversation_key, type, booking_id, summary, status, expires_at, created_at)
                        values (:id, :user, :conversation, :type, :booking, :summary, :status, :expires, :created)
                        """)
                .param("id", action.id()).param("user", userId).param("conversation", conversationKey)
                .param("type", type.name()).param("booking", bookingId).param("summary", summary)
                .param("status", Status.PENDING.name())
                .param("expires", java.sql.Timestamp.from(expiresAt))
                .param("created", java.sql.Timestamp.from(action.createdAt()))
                .update();
        return action;
    }

    /** Only the owner can see an action: someone else's id simply "does not exist". */
    public Optional<PendingAction> findOwned(UUID id, long userId) {
        return db.sql("select * from assistant.pending_action where id = :id and user_id = :user")
                .param("id", id).param("user", userId)
                .query(PendingActionStore::map).optional();
    }

    /** The newest still-open action of a conversation - what a typed "yes" refers to. */
    public Optional<PendingAction> latestPending(String conversationKey) {
        return db.sql("""
                        select * from assistant.pending_action
                        where conversation_key = :conversation and status = 'PENDING'
                        order by created_at desc limit 1
                        """)
                .param("conversation", conversationKey)
                .query(PendingActionStore::map).optional();
    }

    /**
     * Compare-and-set: moves the action only if it is still in {@code from}. A double click or two tabs
     * confirming at once -> exactly one of them gets {@code true} and runs the action.
     */
    public boolean transition(UUID id, Status from, Status to, String result) {
        return db.sql("update assistant.pending_action set status = :to, result = :result where id = :id and status = :from")
                .param("to", to.name()).param("result", result).param("id", id).param("from", from.name())
                .update() == 1;
    }

    private static PendingAction map(ResultSet rs, int row) throws SQLException {
        return new PendingAction(rs.getObject("id", UUID.class), rs.getLong("user_id"), rs.getString("conversation_key"),
                Type.valueOf(rs.getString("type")), rs.getLong("booking_id"), rs.getString("summary"),
                Status.valueOf(rs.getString("status")), rs.getString("result"),
                rs.getTimestamp("expires_at").toInstant(), rs.getTimestamp("created_at").toInstant());
    }
}
