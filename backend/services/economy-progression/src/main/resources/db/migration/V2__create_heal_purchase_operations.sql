CREATE TABLE purchase_operations (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    operation_type VARCHAR(32) NOT NULL,
    owned_monster_id UUID NOT NULL,
    potion_tier VARCHAR(16) NOT NULL,
    price_coins BIGINT NOT NULL,
    heal_amount_hp INTEGER NOT NULL,
    pricing_rule_version VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    failure_code VARCHAR(64),
    response_balance_coins BIGINT,
    collection_operation_id UUID,
    healed_amount_hp INTEGER,
    current_hp INTEGER,
    max_hp INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_purchase_operations_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT uq_purchase_operations_player_type_key
        UNIQUE (player_id, operation_type, idempotency_key),
    CONSTRAINT chk_purchase_operations_type
        CHECK (operation_type = 'HEAL'),
    CONSTRAINT chk_purchase_operations_tier
        CHECK (potion_tier IN ('BASE', 'PRO', 'ULTRA')),
    CONSTRAINT chk_purchase_operations_price
        CHECK (price_coins > 0),
    CONSTRAINT chk_purchase_operations_heal_amount
        CHECK (heal_amount_hp > 0),
    CONSTRAINT chk_purchase_operations_status
        CHECK (status IN ('PENDING', 'DEBITED', 'COMPLETED', 'COMPENSATION_REQUIRED', 'COMPENSATED', 'FAILED')),
    CONSTRAINT chk_purchase_operations_response_balance
        CHECK (response_balance_coins IS NULL OR response_balance_coins >= 0),
    CONSTRAINT chk_purchase_operations_healing_result
        CHECK (
            (healed_amount_hp IS NULL AND current_hp IS NULL AND max_hp IS NULL)
            OR (healed_amount_hp >= 0 AND current_hp > 0 AND max_hp >= current_hp)
        )
);

CREATE INDEX idx_purchase_operations_player_created
    ON purchase_operations (player_id, created_at DESC);

CREATE INDEX idx_purchase_operations_recovery
    ON purchase_operations (status, updated_at)
    WHERE status IN ('DEBITED', 'COMPENSATION_REQUIRED');
