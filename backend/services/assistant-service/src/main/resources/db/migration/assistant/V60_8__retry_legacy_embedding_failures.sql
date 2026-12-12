-- Requeue documents rejected by the old handling of Gemini's missing usage or zero index.
update assistant.policy_document
set embedding_status = 'PENDING',
    embedding_error = null,
    embedding_attempts = 0,
    embedding_revision = gen_random_uuid()
where embedding_status = 'FAILED'
  and embedding_error in ('`usage` is not set', 'Gemini returned an invalid embedding row');
