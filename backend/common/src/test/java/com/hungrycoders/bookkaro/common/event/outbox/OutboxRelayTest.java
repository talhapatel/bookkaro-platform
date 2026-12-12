package com.hungrycoders.bookkaro.common.event.outbox;

import com.hungrycoders.bookkaro.common.event.EventTransport;
import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OutboxRelayTest {

    @Test
    void lateFailureLeavesTheOtherWorkersPublishedResultIntact() throws Exception {
        var clock = Clock.systemUTC();
        var repository = mock(OutboxRepository.class);
        var transport = mock(EventTransport.class);
        var transactions = mock(PlatformTransactionManager.class);
        var json = mock(ObjectMapper.class);
        var event = mock(IntegrationEvent.class);
        String type = IntegrationEvent.class.getName();
        var row = new OutboxMessage(UUID.randomUUID(), type, "booking-1", "{}", clock.instant());
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(json.readValue("{}", IntegrationEvent.class)).thenReturn(event);
        when(repository.findDueIds(any(), any())).thenReturn(List.of(1L));
        when(repository.lockPending(1L)).thenAnswer(call ->
                row.getStatus() == OutboxMessage.Status.PENDING ? Optional.of(row) : Optional.empty());
        when(repository.findById(1L)).thenReturn(Optional.of(row));
        doAnswer(call -> { throw new IllegalStateException("Send failed"); })
                .when(transport).send(eq(type), eq("booking-1"), eq("{}"), eq(event));
        doAnswer(call -> {
            row.markPublished(clock.instant());
            return null;
        }).when(transactions).rollback(any());

        new OutboxRelay(repository, transport, json, clock, transactions, 50, 1).relay();

        assertThat(row.getStatus()).isEqualTo(OutboxMessage.Status.PUBLISHED);
        assertThat(row.getAttempts()).isZero();
    }
}
