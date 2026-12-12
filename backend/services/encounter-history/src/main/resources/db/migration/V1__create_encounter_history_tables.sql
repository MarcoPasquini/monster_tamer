CREATE TABLE encounter_history_entries (
    id UUID PRIMARY KEY,
    encounter_id UUID NOT NULL,
    settlement_id UUID NOT NULL,
    player_id UUID NOT NULL,
    outcome VARCHAR(16) NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    settled_at TIMESTAMP WITH TIME ZONE NOT NULL,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL,
    total_turns INTEGER NOT NULL,
    threshold INTEGER NOT NULL,
    coins_earned INTEGER NOT NULL,
    base_coins INTEGER NOT NULL,
    duplicate_bonus_coins INTEGER NOT NULL,
    wallet_transaction_id UUID,
    acquisition_outcome VARCHAR(32) NOT NULL,
    opponent_species_id UUID NOT NULL,
    opponent_species_name VARCHAR(120) NOT NULL,
    opponent_level INTEGER NOT NULL,
    opponent_snapshot JSONB NOT NULL,
    team_snapshot JSONB NOT NULL,
    consequences_snapshot JSONB NOT NULL,
    CONSTRAINT uq_encounter_history_entries_encounter_id UNIQUE (encounter_id),
    CONSTRAINT uq_encounter_history_entries_settlement_id UNIQUE (settlement_id),
    CONSTRAINT chk_encounter_history_entries_outcome CHECK (
        outcome IN ('VICTORY', 'DEFEAT', 'FLIGHT')
    ),
    CONSTRAINT chk_encounter_history_entries_total_turns CHECK (total_turns >= 1),
    CONSTRAINT chk_encounter_history_entries_threshold CHECK (threshold >= 0),
    CONSTRAINT chk_encounter_history_entries_coins_non_negative CHECK (
        coins_earned >= 0 AND base_coins >= 0 AND duplicate_bonus_coins >= 0
    ),
    CONSTRAINT chk_encounter_history_entries_coins_sum CHECK (
        coins_earned = base_coins + duplicate_bonus_coins
    ),
    CONSTRAINT chk_encounter_history_entries_non_victory_rewards CHECK (
        outcome = 'VICTORY' OR (
            coins_earned = 0 AND
            base_coins = 0 AND
            duplicate_bonus_coins = 0 AND
            acquisition_outcome = 'NONE'
        )
    ),
    CONSTRAINT chk_encounter_history_entries_acquisition_outcome CHECK (
        acquisition_outcome IN ('NONE', 'ACQUIRED', 'UPGRADED', 'DUPLICATE_BONUS_ELIGIBLE')
    ),
    CONSTRAINT chk_encounter_history_entries_opponent_level CHECK (
        opponent_level BETWEEN 1 AND 100
    )
);

CREATE INDEX idx_encounter_history_entries_player_completed
    ON encounter_history_entries (player_id, completed_at DESC, id DESC);

CREATE INDEX idx_encounter_history_entries_player_outcome_completed
    ON encounter_history_entries (player_id, outcome, completed_at DESC, id DESC);

CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    event_version INTEGER NOT NULL,
    encounter_id UUID NOT NULL,
    settlement_id UUID NOT NULL,
    correlation_id VARCHAR(128),
    causation_id VARCHAR(128),
    processing_result VARCHAR(32) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_processed_events_version CHECK (event_version >= 1),
    CONSTRAINT chk_processed_events_result CHECK (
        processing_result IN ('RECORDED', 'DUPLICATE_ENCOUNTER')
    )
);

CREATE INDEX idx_processed_events_encounter_id
    ON processed_events (encounter_id);
