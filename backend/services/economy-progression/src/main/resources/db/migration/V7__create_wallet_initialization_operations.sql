CREATE TABLE wallet_initialization_operations (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    wallet_balance_coins BIGINT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_wallet_init_ops_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT uq_wallet_init_ops_key
        UNIQUE (idempotency_key),
    CONSTRAINT chk_wallet_init_ops_balance
        CHECK (wallet_balance_coins >= 0)
);

CREATE INDEX idx_wallet_init_ops_player
    ON wallet_initialization_operations (player_id);
