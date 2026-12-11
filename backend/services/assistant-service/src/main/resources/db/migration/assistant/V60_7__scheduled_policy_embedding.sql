alter table assistant.policy_document
    add column uploaded_by bigint,
    add column embedding_revision uuid not null default gen_random_uuid(),
    drop column next_attempt_at,
    drop column claimed_at;

update assistant.policy_document set embedding_status = 'PENDING' where embedding_status = 'EMBEDDING';
