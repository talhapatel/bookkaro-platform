-- All policy documents now live in assistant.policy_document:
-- the built-in .md files are copied in at start-up (source BUILT_IN), uploads are source UPLOADED.
alter table assistant.policy_document
    add column source           varchar(10) not null default 'UPLOADED',  -- BUILT_IN | UPLOADED
    add column enabled          boolean     not null default true,        -- false = the assistant ignores it
    add column embedding_status varchar(12) not null default 'PENDING',   -- PENDING | EMBEDDED | FAILED | NO_MODEL
    add column embedding_error  varchar(500),                             -- why embedding failed (shown in the UI)
    add column embedded_at      timestamptz;
