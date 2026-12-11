-- DATABASE PER SERVICE: one Postgres server (cheap for a laptop), but six separate databases.
-- All services use the same database user to keep the demo simple; in production
-- each service gets its own user that can open ONLY its own database (and often its own server).
-- Safe to run again: a database is created only if it does not exist yet (psql's \gexec runs each result row).
SELECT format('CREATE DATABASE %I', db)
FROM unnest(ARRAY['identity_db', 'catalog_db', 'booking_db', 'payment_db', 'notification_db', 'assistant_db']) AS db
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = db)
\gexec
