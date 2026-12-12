ALTER TABLE processed_events
    ADD COLUMN payload_hash VARCHAR(64);

UPDATE processed_events
SET payload_hash = repeat('0', 64)
WHERE payload_hash IS NULL;

ALTER TABLE processed_events
    ALTER COLUMN payload_hash SET NOT NULL,
    ADD CONSTRAINT chk_processed_events_payload_hash CHECK (char_length(payload_hash) = 64);
