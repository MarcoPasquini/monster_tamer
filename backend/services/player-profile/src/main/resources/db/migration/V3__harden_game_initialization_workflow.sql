ALTER TABLE game_initializations
    ADD COLUMN requested_profile_json JSONB,
    ADD COLUMN lease_token UUID,
    ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN wallet_operation_id UUID;

CREATE INDEX idx_game_initializations_recovery
    ON game_initializations (status, next_attempt_at, lease_until)
    WHERE status IN ('PENDING', 'STARTER_GRANTED', 'WALLET_INITIALIZED');
