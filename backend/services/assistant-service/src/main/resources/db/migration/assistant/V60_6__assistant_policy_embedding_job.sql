-- Embedding now works like the outbox: a background job picks documents that are not embedded yet,
-- claims one at a time, embeds it and retries with a growing wait when the embedding API fails.
alter table assistant.policy_document
    add column embedding_model    varchar(100),                   -- the model that made the current vectors
    add column embedding_attempts int         not null default 0, -- failed tries since the last change
    add column next_attempt_at    timestamptz not null default now(), -- the job waits until then
    add column claimed_at         timestamptz;                    -- when a worker started (status EMBEDDING)

-- "no model" is not stored any more: the document simply waits (PENDING) and the page explains why
update assistant.policy_document set embedding_status = 'PENDING' where embedding_status = 'NO_MODEL';

create index policy_document_due on assistant.policy_document (embedding_status, next_attempt_at);

-- Vectors belong to their document: deleting a document deletes its vectors.
delete from assistant.policy_chunk c
where not exists (select 1 from assistant.policy_document d where d.name = c.document);
alter table assistant.policy_chunk
    add constraint policy_chunk_document_fk
        foreign key (document) references assistant.policy_document (name) on delete cascade;

-- The job decides from the document's status what to embed, so the per-row hash is not needed.
alter table assistant.policy_chunk drop column content_hash;
