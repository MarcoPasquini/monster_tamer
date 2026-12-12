CREATE TABLE encounter_settlements (
    id UUID PRIMARY KEY,
    encounter_id UUID NOT NULL,
    player_id UUID NOT NULL,
    completion_event_id UUID NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    event_payload JSONB NOT NULL,
    encounter_completed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    correlation_id VARCHAR(128) NOT NULL,
    causation_id VARCHAR(128),
    reward_coins_per_max_hp BIGINT NOT NULL,
    reward_threshold_increment_percent INTEGER NOT NULL,
    reward_duplicate_bonus_percent INTEGER NOT NULL,
    reward_rule_version VARCHAR(64) NOT NULL,
    base_reward_coins BIGINT,
    duplicate_bonus_coins BIGINT,
    collection_operation_id UUID,
    consequence_payload JSONB,
    wallet_transaction_id UUID,
    result_payload JSONB,
    failure_code VARCHAR(64),
    recovery_attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE,
    lease_until TIMESTAMP WITH TIME ZONE,
    last_error VARCHAR(128),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_encounter_settlements_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT fk_encounter_settlements_wallet_transaction
        FOREIGN KEY (wallet_transaction_id) REFERENCES wallet_transactions (id),
    CONSTRAINT uq_encounter_settlements_encounter UNIQUE (encounter_id),
    CONSTRAINT chk_encounter_settlements_status
        CHECK (status IN ('PENDING', 'COLLECTION_APPLIED', 'COMPLETED', 'FAILED')),
    CONSTRAINT chk_encounter_settlements_rewards
        CHECK (
            (base_reward_coins IS NULL AND duplicate_bonus_coins IS NULL)
            OR (
                base_reward_coins IS NOT NULL
                AND duplicate_bonus_coins IS NOT NULL
                AND base_reward_coins >= 0
                AND duplicate_bonus_coins >= 0
            )
        ),
    CONSTRAINT chk_encounter_settlements_reward_rule
        CHECK (
            reward_coins_per_max_hp > 0
            AND reward_threshold_increment_percent >= 0
            AND reward_duplicate_bonus_percent >= 0
        ),
    CONSTRAINT chk_encounter_settlements_recovery CHECK (recovery_attempts >= 0)
);

CREATE INDEX idx_encounter_settlements_recovery
    ON encounter_settlements (next_attempt_at, updated_at)
    WHERE status IN ('PENDING', 'COLLECTION_APPLIED');

CREATE INDEX idx_encounter_settlements_player_created
    ON encounter_settlements (player_id, created_at DESC);

CREATE TABLE settlement_processed_events (
    event_id UUID PRIMARY KEY,
    settlement_id UUID NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_settlement_processed_events_settlement
        FOREIGN KEY (settlement_id) REFERENCES encounter_settlements (id)
);

CREATE TABLE economy_outbox_events (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    event_version INTEGER NOT NULL,
    correlation_id VARCHAR(128),
    causation_id VARCHAR(128),
    payload JSONB NOT NULL,
    status VARCHAR(24) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_economy_outbox_events_aggregate_type UNIQUE (aggregate_id, event_type),
    CONSTRAINT chk_economy_outbox_events_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    CONSTRAINT chk_economy_outbox_events_version CHECK (event_version >= 1),
    CONSTRAINT chk_economy_outbox_events_attempts CHECK (attempt_count >= 0),
    CONSTRAINT chk_economy_outbox_events_published_consistency CHECK (
        (status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR (status <> 'PUBLISHED' AND published_at IS NULL)
    )
);

CREATE INDEX idx_economy_outbox_events_pending
    ON economy_outbox_events (next_attempt_at, created_at)
    WHERE status = 'PENDING';

ALTER TABLE wallet_transactions
    DROP CONSTRAINT IF EXISTS chk_wallet_transactions_sign,
    ADD CONSTRAINT chk_wallet_transactions_sign
        CHECK (
            (transaction_type IN ('DAILY_BONUS', 'PURCHASE_REVERSAL', 'ENCOUNTER_REWARD') AND amount_coins > 0)
            OR (transaction_type IN ('POTION_PURCHASE', 'LEVEL_UPGRADE_PURCHASE') AND amount_coins < 0)
            OR transaction_type NOT IN (
                'DAILY_BONUS', 'PURCHASE_REVERSAL', 'ENCOUNTER_REWARD',
                'POTION_PURCHASE', 'LEVEL_UPGRADE_PURCHASE'
            )
        );
