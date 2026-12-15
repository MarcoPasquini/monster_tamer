ALTER TABLE economy_idempotency_records
    ADD COLUMN already_claimed BOOLEAN NOT NULL DEFAULT FALSE;
