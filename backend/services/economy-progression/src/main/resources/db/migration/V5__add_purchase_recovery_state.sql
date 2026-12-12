ALTER TABLE purchase_operations
    ADD COLUMN recovery_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN lease_until TIMESTAMP WITH TIME ZONE,
    ADD COLUMN last_error VARCHAR(128),
    ADD CONSTRAINT chk_purchase_operations_recovery_attempts CHECK (recovery_attempts >= 0);

ALTER TABLE upgrade_purchase_operations
    ADD COLUMN recovery_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN lease_until TIMESTAMP WITH TIME ZONE,
    ADD COLUMN last_error VARCHAR(128),
    ADD CONSTRAINT chk_upgrade_purchase_operations_recovery_attempts CHECK (recovery_attempts >= 0);

UPDATE purchase_operations
SET next_attempt_at = updated_at
WHERE status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED');

UPDATE upgrade_purchase_operations
SET next_attempt_at = updated_at
WHERE status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED');

DROP INDEX IF EXISTS idx_purchase_operations_recovery;
CREATE INDEX idx_purchase_operations_recovery
    ON purchase_operations (next_attempt_at, updated_at)
    WHERE status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED');

DROP INDEX IF EXISTS idx_upgrade_purchase_operations_recovery;
CREATE INDEX idx_upgrade_purchase_operations_recovery
    ON upgrade_purchase_operations (next_attempt_at, updated_at)
    WHERE status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED');
