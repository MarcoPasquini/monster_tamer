CREATE TABLE owned_monsters (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    species_id UUID NOT NULL,
    level INTEGER NOT NULL,
    current_hp INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL,
    knockdown_until TIMESTAMP WITH TIME ZONE NULL,
    acquired_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_owned_monsters_player_species UNIQUE (player_id, species_id),
    CONSTRAINT uq_owned_monsters_id_player UNIQUE (id, player_id),
    CONSTRAINT chk_owned_monsters_level CHECK (level BETWEEN 1 AND 100),
    CONSTRAINT chk_owned_monsters_current_hp CHECK (current_hp >= 0),
    CONSTRAINT chk_owned_monsters_status CHECK (status IN ('AVAILABLE', 'KNOCKED_DOWN')),
    CONSTRAINT chk_owned_monsters_knockdown_consistency CHECK (
        (status = 'KNOCKED_DOWN' AND current_hp = 0 AND knockdown_until IS NOT NULL)
        OR (status = 'AVAILABLE' AND current_hp > 0 AND knockdown_until IS NULL)
    )
);

CREATE INDEX idx_owned_monsters_player_id ON owned_monsters (player_id);
CREATE INDEX idx_owned_monsters_knockdown_until ON owned_monsters (status, knockdown_until) WHERE status = 'KNOCKED_DOWN';

CREATE TABLE teams (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_teams_player_id UNIQUE (player_id),
    CONSTRAINT uq_teams_id_player UNIQUE (id, player_id),
    CONSTRAINT chk_teams_version CHECK (version >= 1)
);

CREATE TABLE team_slots (
    team_id UUID NOT NULL,
    slot_position INTEGER NOT NULL,
    player_id UUID NOT NULL,
    owned_monster_id UUID NOT NULL,
    PRIMARY KEY (team_id, slot_position),
    CONSTRAINT uq_team_slots_team_monster UNIQUE (team_id, owned_monster_id),
    CONSTRAINT chk_team_slots_position CHECK (slot_position BETWEEN 1 AND 3),
    CONSTRAINT fk_team_slots_teams FOREIGN KEY (team_id, player_id)
        REFERENCES teams (id, player_id) ON DELETE CASCADE,
    CONSTRAINT fk_team_slots_owned_monsters FOREIGN KEY (owned_monster_id, player_id)
        REFERENCES owned_monsters (id, player_id) ON DELETE CASCADE
);

CREATE INDEX idx_team_slots_owned_monster_id ON team_slots (owned_monster_id);

CREATE TABLE collection_operations (
    id UUID PRIMARY KEY,
    operation_type VARCHAR(40) NOT NULL,
    operation_key VARCHAR(160) NOT NULL,
    idempotency_key VARCHAR(160) NULL,
    player_id UUID NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    response_status INTEGER NOT NULL,
    response_payload JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_collection_operations_type_key UNIQUE (operation_type, operation_key),
    CONSTRAINT chk_collection_operations_type CHECK (
        operation_type IN (
            'STARTER_INITIALIZATION',
            'PURCHASE_HEAL',
            'PURCHASE_LEVEL_UPGRADE',
            'ENCOUNTER_CONSEQUENCES'
        )
    ),
    CONSTRAINT chk_collection_operations_status CHECK (response_status BETWEEN 200 AND 299)
);

CREATE UNIQUE INDEX uq_collection_operations_player_starter
    ON collection_operations (player_id)
    WHERE operation_type = 'STARTER_INITIALIZATION';

CREATE UNIQUE INDEX uq_collection_operations_player_type_idempotency
    ON collection_operations (player_id, operation_type, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_collection_operations_player_created
    ON collection_operations (player_id, created_at DESC);
