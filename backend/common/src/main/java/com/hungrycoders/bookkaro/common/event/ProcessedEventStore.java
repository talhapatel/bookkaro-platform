package com.hungrycoders.bookkaro.common.event;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Idempotent consumer support. Listeners record (eventId, consumer) in the same transaction as their work,
 * so a redelivered event is skipped.
 * <pre>
 * if (!processed.firstTime(event.eventId(), "notification.booking-confirmed")) return;
 * </pre>
 */
@Component
public class ProcessedEventStore {

    private final JdbcClient db;

    ProcessedEventStore(JdbcClient db) {
        this.db = db;
    }

    /** @return true the first time this consumer sees the event */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstTime(UUID eventId, String consumer) {
        int inserted = db.sql("""
                        insert into platform.processed_event (event_id, consumer, processed_at)
                        values (:id, :consumer, current_timestamp)
                        on conflict do nothing
                        """)
                .param("id", eventId)
                .param("consumer", consumer)
                .update();
        return inserted == 1;
    }
}
