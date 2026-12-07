-- Actions the AI PROPOSED but a human has not confirmed yet ("Confirm & pay", "Cancel booking").
-- Two-step commit for AI actions: the model can only PREPARE; the customer's click (or typed "yes") EXECUTES.
create table assistant.pending_action (
    id               uuid         primary key,
    user_id          bigint       not null,
    conversation_key varchar(160) not null,
    type             varchar(20)  not null,   -- PAY_BOOKING | CANCEL_BOOKING
    booking_id       bigint       not null,
    summary          text         not null,
    status           varchar(12)  not null,   -- PENDING -> RUNNING -> DONE | FAILED, or REJECTED / EXPIRED
    result           text,
    expires_at       timestamptz  not null,
    created_at       timestamptz  not null
);

create index pending_action_by_conversation on assistant.pending_action (conversation_key, created_at desc);
