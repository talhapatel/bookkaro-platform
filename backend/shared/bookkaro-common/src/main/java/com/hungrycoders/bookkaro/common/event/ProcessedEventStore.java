package com.hungrycoders.bookkaro.common.event;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * <b>Idempotent Consumer</b> pattern.
 *
 * <p>Message delivery is "at least once": after a crash the same event can arrive twice.
 * Each listener records (eventId, consumer) in the SAME transaction as its own work.
 * A second delivery finds the row and is skipped, so a booking is never confirmed twice.
 *
 * <pre>
 * if (!processed.firstTime(event.eventId(), "notification.booking-confirmed")) return;
 * ... do the work ...
 * </pre>
 */
@Component
public class ProcessedEventStore {

    private final JdbcClient db;

    ProcessedEventStore(JdbcClient db) {
        this.db = db;
    }

    /** @return true the first time this consumer sees the event, false for duplicates. */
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
