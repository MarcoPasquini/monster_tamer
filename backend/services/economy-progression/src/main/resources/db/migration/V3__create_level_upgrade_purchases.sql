CREATE TABLE monster_upgrade_pricing (
    player_id UUID NOT NULL,
    owned_monster_id UUID NOT NULL,
    successful_upgrades INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (player_id, owned_monster_id),
    CONSTRAINT fk_monster_upgrade_pricing_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT chk_monster_upgrade_pricing_count
        CHECK (successful_upgrades >= 0)
);

CREATE TABLE upgrade_purchase_operations (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    owned_monster_id UUID NOT NULL,
    successful_upgrades_before_purchase INTEGER NOT NULL,
    price_coins BIGINT NOT NULL,
    pricing_rule_version VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    failure_code VARCHAR(64),
    response_balance_coins BIGINT,
    collection_operation_id UUID,
    expected_level INTEGER,
    new_level INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_upgrade_purchase_operations_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT uq_upgrade_purchase_operations_player_key
        UNIQUE (player_id, idempotency_key),
    CONSTRAINT chk_upgrade_purchase_operations_count
        CHECK (successful_upgrades_before_purchase >= 0),
    CONSTRAINT chk_upgrade_purchase_operations_price
        CHECK (price_coins > 0),
    CONSTRAINT chk_upgrade_purchase_operations_status
        CHECK (status IN ('PENDING', 'DEBITED', 'COMPLETED', 'COMPENSATION_REQUIRED', 'COMPENSATED', 'FAILED')),
    CONSTRAINT chk_upgrade_purchase_operations_response_balance
        CHECK (response_balance_coins IS NULL OR response_balance_coins >= 0),
    CONSTRAINT chk_upgrade_purchase_operations_levels
        CHECK (
            (expected_level IS NULL AND new_level IS NULL)
            OR (expected_level > 0 AND (new_level IS NULL OR new_level = expected_level + 1))
        )
);

CREATE UNIQUE INDEX uq_upgrade_purchase_operations_monster_active
    ON upgrade_purchase_operations (player_id, owned_monster_id)
    WHERE status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED');

CREATE INDEX idx_upgrade_purchase_operations_recovery
    ON upgrade_purchase_operations (status, updated_at)
    WHERE status IN ('DEBITED', 'COMPENSATION_REQUIRED');
