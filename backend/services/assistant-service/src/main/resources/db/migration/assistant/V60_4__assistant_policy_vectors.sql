-- Vector search for policies (RAG).
-- Needs the pgvector extension: our Postgres image is pgvector/pgvector:pg17 everywhere.
create extension if not exists vector;

-- One row per policy section ("## " heading), for built-in and uploaded documents.
-- The ORIGINAL text stays where it was (assistant.policy_document for uploads, the .md files for built-in);
-- this table only holds what search needs: the section text and its vector.
create table assistant.policy_chunk (
    id           varchar(200) primary key,   -- e.g. "cancellation-and-refunds#2"
    document     varchar(60)  not null,      -- document name
    title        varchar(200) not null,
    section      varchar(300) not null,
    content      text         not null,      -- the section text sent to the AI
    content_hash varchar(64)  not null,      -- hash of document + model: re-embed only when one changes
    model        varchar(100) not null,      -- the embedding model that made the vector
    embedding    vector       not null,      -- the meaning of the section as numbers
    created_at   timestamptz  not null
);
create index policy_chunk_by_document on assistant.policy_chunk (document);
