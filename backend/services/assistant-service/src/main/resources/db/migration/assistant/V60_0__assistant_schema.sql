-- ASSISTANT SERVICE. Owns database assistant_db (schema "assistant").
-- (assistant.policy_chunk with the pgvector column is created at runtime by PgVectorKnowledgeBase,
--  because the "vector" extension only exists when the AI profile/pgvector image is used.)
create schema if not exists assistant;

-- Conversation memory that survives restarts and is shared by all app instances.
create table assistant.chat_message (
    conversation_id varchar(120) not null,
    position        int          not null,
    message_type    varchar(12)  not null,
    content         text         not null,
    created_at      timestamptz  not null,
    primary key (conversation_id, position)
);
