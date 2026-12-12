CREATE TABLE player_profile.avatars (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    image_key VARCHAR(128) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_avatars_code UNIQUE (code),
    CONSTRAINT uq_avatars_image_key UNIQUE (image_key),
    CONSTRAINT chk_avatars_code_non_blank CHECK (btrim(code) <> ''),
    CONSTRAINT chk_avatars_name_non_blank CHECK (btrim(name) <> ''),
    CONSTRAINT chk_avatars_image_key_non_blank CHECK (btrim(image_key) <> ''),
    CONSTRAINT chk_avatars_sort_order CHECK (sort_order >= 0)
);

CREATE TABLE player_profile.factions (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    affinity_element VARCHAR(32) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_factions_code UNIQUE (code),
    CONSTRAINT chk_factions_code_non_blank CHECK (btrim(code) <> ''),
    CONSTRAINT chk_factions_name_non_blank CHECK (btrim(name) <> ''),
    CONSTRAINT chk_factions_description_non_blank CHECK (btrim(description) <> ''),
    CONSTRAINT chk_factions_affinity_element CHECK (
        affinity_element IN ('FIRE', 'WATER', 'GRASS', 'ELECTRIC', 'EARTH', 'ICE', 'NORMAL')
    ),
    CONSTRAINT chk_factions_sort_order CHECK (sort_order >= 0)
);

CREATE TABLE player_profile.player_profiles (
    player_id UUID PRIMARY KEY,
    display_name VARCHAR(32),
    normalized_display_name VARCHAR(32),
    avatar_id UUID,
    faction_id UUID,
    timezone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    initialized BOOLEAN NOT NULL DEFAULT FALSE,
    initialized_at TIMESTAMP WITH TIME ZONE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_player_profiles_avatars FOREIGN KEY (avatar_id) REFERENCES player_profile.avatars (id),
    CONSTRAINT fk_player_profiles_factions FOREIGN KEY (faction_id) REFERENCES player_profile.factions (id),
    CONSTRAINT chk_player_profiles_display_name_length CHECK (
        display_name IS NULL OR (char_length(display_name) BETWEEN 3 AND 32)
    ),
    CONSTRAINT chk_player_profiles_display_name_sync CHECK (
        (display_name IS NULL AND normalized_display_name IS NULL)
        OR (display_name IS NOT NULL AND normalized_display_name = lower(display_name))
    ),
    CONSTRAINT chk_player_profiles_timezone_non_blank CHECK (btrim(timezone) <> ''),
    CONSTRAINT chk_player_profiles_initialized_at CHECK (
        (initialized = FALSE AND initialized_at IS NULL)
        OR (initialized = TRUE AND initialized_at IS NOT NULL)
    ),
    CONSTRAINT chk_player_profiles_version CHECK (version >= 0)
);

CREATE INDEX idx_player_profiles_normalized_display_name
    ON player_profile.player_profiles (normalized_display_name);

CREATE INDEX idx_player_profiles_faction_id
    ON player_profile.player_profiles (faction_id);

CREATE TABLE player_profile.game_initializations (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint VARCHAR(64) NOT NULL,
    starter_species_ids JSONB NOT NULL,
    status VARCHAR(32) NOT NULL,
    starter_operation_id UUID,
    starter_result_json JSONB,
    wallet_balance_coins BIGINT,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    lease_until TIMESTAMP WITH TIME ZONE,
    failure_code VARCHAR(64),
    failure_reason VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_game_initializations_player_profiles FOREIGN KEY (player_id)
        REFERENCES player_profile.player_profiles (player_id),
    CONSTRAINT uq_game_initializations_player_key UNIQUE (player_id, idempotency_key),
    CONSTRAINT chk_game_initializations_key_non_blank CHECK (btrim(idempotency_key) <> ''),
    CONSTRAINT chk_game_initializations_fingerprint CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT chk_game_initializations_status CHECK (
        status IN ('PENDING', 'STARTER_GRANTED', 'WALLET_INITIALIZED', 'COMPLETED', 'FAILED')
    ),
    CONSTRAINT chk_game_initializations_wallet_balance CHECK (
        wallet_balance_coins IS NULL OR wallet_balance_coins >= 0
    ),
    CONSTRAINT chk_game_initializations_attempt_count CHECK (attempt_count >= 0),
    CONSTRAINT chk_game_initializations_completed_at CHECK (
        (status = 'COMPLETED' AND completed_at IS NOT NULL)
        OR (status <> 'COMPLETED' AND completed_at IS NULL)
    ),
    CONSTRAINT chk_game_initializations_starter_consistency CHECK (
        status NOT IN ('STARTER_GRANTED', 'WALLET_INITIALIZED', 'COMPLETED')
        OR (starter_operation_id IS NOT NULL AND starter_result_json IS NOT NULL)
    ),
    CONSTRAINT chk_game_initializations_wallet_consistency CHECK (
        status NOT IN ('WALLET_INITIALIZED', 'COMPLETED')
        OR wallet_balance_coins IS NOT NULL
    )
);

CREATE UNIQUE INDEX uq_game_initializations_player_active
    ON player_profile.game_initializations (player_id)
    WHERE status IN ('PENDING', 'STARTER_GRANTED', 'WALLET_INITIALIZED', 'COMPLETED');

CREATE INDEX idx_game_initializations_status_updated
    ON player_profile.game_initializations (status, updated_at);

CREATE TABLE player_profile.friendships (
    id UUID PRIMARY KEY,
    player_low_id UUID NOT NULL,
    player_high_id UUID NOT NULL,
    requester_id UUID NOT NULL,
    addressee_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    accepted_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_friendships_player_low FOREIGN KEY (player_low_id)
        REFERENCES player_profile.player_profiles (player_id),
    CONSTRAINT fk_friendships_player_high FOREIGN KEY (player_high_id)
        REFERENCES player_profile.player_profiles (player_id),
    CONSTRAINT chk_friendships_no_self CHECK (player_low_id < player_high_id),
    CONSTRAINT chk_friendships_participants CHECK (
        (requester_id = player_low_id AND addressee_id = player_high_id)
        OR (requester_id = player_high_id AND addressee_id = player_low_id)
    ),
    CONSTRAINT chk_friendships_status CHECK (status IN ('PENDING', 'ACCEPTED')),
    CONSTRAINT chk_friendships_accepted_at CHECK (
        (status = 'PENDING' AND accepted_at IS NULL)
        OR (status = 'ACCEPTED' AND accepted_at IS NOT NULL)
    ),
    CONSTRAINT uq_friendships_canonical_pair UNIQUE (player_low_id, player_high_id)
);

CREATE INDEX idx_friendships_requester_status
    ON player_profile.friendships (requester_id, status);

CREATE INDEX idx_friendships_addressee_status
    ON player_profile.friendships (addressee_id, status);

CREATE INDEX idx_friendships_player_high
    ON player_profile.friendships (player_high_id);
