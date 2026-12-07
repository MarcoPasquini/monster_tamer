CREATE TABLE wallets (
    player_id UUID PRIMARY KEY,
    balance_coins BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_wallets_balance_non_negative CHECK (balance_coins >= 0),
    CONSTRAINT chk_wallets_version_non_negative CHECK (version >= 0)
);

CREATE TABLE wallet_transactions (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    transaction_type VARCHAR(32) NOT NULL,
    amount_coins BIGINT NOT NULL,
    operation_reference UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_wallet_transactions_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT uq_wallet_transactions_operation
        UNIQUE (player_id, transaction_type, operation_reference),
    CONSTRAINT chk_wallet_transactions_daily_bonus_amount
        CHECK (transaction_type <> 'DAILY_BONUS' OR amount_coins > 0)
);

CREATE INDEX idx_wallet_transactions_player_created
    ON wallet_transactions (player_id, created_at DESC);

CREATE TABLE player_streaks (
    player_id UUID PRIMARY KEY,
    current_streak INTEGER NOT NULL,
    last_game_date DATE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_player_streaks_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT chk_player_streaks_current_streak
        CHECK (current_streak > 0)
);

CREATE TABLE daily_bonus_claims (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    game_date DATE NOT NULL,
    streak_days INTEGER NOT NULL,
    amount_coins BIGINT NOT NULL,
    wallet_transaction_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_daily_bonus_claims_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT fk_daily_bonus_claims_wallet_transactions
        FOREIGN KEY (wallet_transaction_id) REFERENCES wallet_transactions (id),
    CONSTRAINT uq_daily_bonus_claims_player_date UNIQUE (player_id, game_date),
    CONSTRAINT uq_daily_bonus_claims_wallet_transaction UNIQUE (wallet_transaction_id),
    CONSTRAINT chk_daily_bonus_claims_streak CHECK (streak_days > 0),
    CONSTRAINT chk_daily_bonus_claims_amount CHECK (amount_coins > 0)
);

CREATE INDEX idx_daily_bonus_claims_player_date
    ON daily_bonus_claims (player_id, game_date DESC);

CREATE TABLE economy_idempotency_records (
    player_id UUID NOT NULL,
    operation_type VARCHAR(48) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint VARCHAR(128) NOT NULL,
    claim_id UUID NOT NULL,
    response_balance_coins BIGINT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (player_id, operation_type, idempotency_key),
    CONSTRAINT fk_economy_idempotency_records_wallets
        FOREIGN KEY (player_id) REFERENCES wallets (player_id),
    CONSTRAINT fk_economy_idempotency_records_claims
        FOREIGN KEY (claim_id) REFERENCES daily_bonus_claims (id),
    CONSTRAINT chk_economy_idempotency_records_balance
        CHECK (response_balance_coins >= 0)
);
