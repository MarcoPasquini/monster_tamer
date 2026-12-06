CREATE TABLE encounter_option_sets (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    status VARCHAR(24) NOT NULL,
    locked_species_id UUID NOT NULL,
    locked_threshold INTEGER NOT NULL,
    team_levels_fingerprint VARCHAR(32) NOT NULL,
    team_version BIGINT NOT NULL,
    option_payload JSONB NOT NULL,
    idempotency_key VARCHAR(128),
    request_fingerprint VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_encounter_option_sets_status CHECK (status IN ('PENDING', 'CONSUMED')),
    CONSTRAINT chk_encounter_option_sets_team_version CHECK (team_version >= 0)
);

CREATE UNIQUE INDEX uq_encounter_option_sets_pending_player
    ON encounter_option_sets (player_id)
    WHERE status = 'PENDING';

CREATE UNIQUE INDEX uq_encounter_option_sets_player_idem
    ON encounter_option_sets (player_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_encounter_option_sets_player
    ON encounter_option_sets (player_id, created_at DESC);

CREATE TABLE encounters (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    option_set_id UUID NOT NULL,
    status VARCHAR(24) NOT NULL,
    phase VARCHAR(32) NOT NULL,
    version BIGINT NOT NULL,
    turn_number INTEGER NOT NULL,
    next_action_sequence INTEGER NOT NULL,
    threshold INTEGER NOT NULL,
    active_monster_id UUID NOT NULL,
    flight_penalty_monster_id UUID,
    start_idempotency_key VARCHAR(128) NOT NULL,
    start_fingerprint VARCHAR(64) NOT NULL,
    team_snapshot JSONB NOT NULL,
    opponent_snapshot JSONB NOT NULL,
    battle_state JSONB NOT NULL,
    last_turn_summary JSONB,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_encounters_option_set FOREIGN KEY (option_set_id) REFERENCES encounter_option_sets (id),
    CONSTRAINT uq_encounters_option_set UNIQUE (option_set_id),
    CONSTRAINT uq_encounters_player_start_key UNIQUE (player_id, start_idempotency_key),
    CONSTRAINT chk_encounters_status CHECK (status IN ('ACTIVE', 'VICTORY', 'DEFEAT', 'FLIGHT')),
    CONSTRAINT chk_encounters_phase CHECK (phase IN ('AWAITING_ACTION', 'AWAITING_FORCED_SWITCH', 'COMPLETED')),
    CONSTRAINT chk_encounters_version CHECK (version >= 1),
    CONSTRAINT chk_encounters_turn_number CHECK (turn_number >= 1),
    CONSTRAINT chk_encounters_next_action_sequence CHECK (next_action_sequence >= 1),
    CONSTRAINT chk_encounters_completion_consistency CHECK (
        (status = 'ACTIVE' AND phase <> 'COMPLETED' AND completed_at IS NULL) OR
        (status <> 'ACTIVE' AND phase = 'COMPLETED' AND completed_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_encounters_active_player
    ON encounters (player_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_encounters_player_started
    ON encounters (player_id, started_at DESC);

CREATE TABLE encounter_actions (
    id UUID PRIMARY KEY,
    encounter_id UUID NOT NULL,
    sequence_number INTEGER NOT NULL,
    command_id UUID NOT NULL,
    idempotency_key VARCHAR(128),
    request_fingerprint VARCHAR(64) NOT NULL,
    action_type VARCHAR(24) NOT NULL,
    action_payload JSONB NOT NULL,
    summary_payload JSONB NOT NULL,
    state_after_payload JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_encounter_actions_encounter FOREIGN KEY (encounter_id) REFERENCES encounters (id),
    CONSTRAINT uq_encounter_actions_seq UNIQUE (encounter_id, sequence_number),
    CONSTRAINT uq_encounter_actions_cmd UNIQUE (encounter_id, command_id),
    CONSTRAINT chk_encounter_actions_sequence CHECK (sequence_number >= 1),
    CONSTRAINT chk_encounter_actions_type CHECK (action_type IN ('ATTACK', 'SWITCH', 'FLIGHT'))
);

CREATE UNIQUE INDEX uq_encounter_actions_idem
    ON encounter_actions (encounter_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE TABLE outbox_events (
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
    CONSTRAINT uq_outbox_events_aggregate_type UNIQUE (aggregate_id, event_type),
    CONSTRAINT chk_outbox_events_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    CONSTRAINT chk_outbox_events_version CHECK (event_version >= 1),
    CONSTRAINT chk_outbox_events_attempts CHECK (attempt_count >= 0),
    CONSTRAINT chk_outbox_events_published_consistency CHECK (
        (status = 'PUBLISHED' AND published_at IS NOT NULL) OR
        (status <> 'PUBLISHED' AND published_at IS NULL)
    )
);

CREATE INDEX idx_outbox_events_pending
    ON outbox_events (next_attempt_at, created_at)
    WHERE status = 'PENDING';
