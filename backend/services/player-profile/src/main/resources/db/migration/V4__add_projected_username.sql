ALTER TABLE player_profile.player_profiles
    ADD COLUMN username VARCHAR(128),
    ADD COLUMN normalized_username VARCHAR(128),
    ADD CONSTRAINT chk_player_profiles_username_non_blank CHECK (
        username IS NULL OR btrim(username) <> ''
    ),
    ADD CONSTRAINT chk_player_profiles_username_sync CHECK (
        (username IS NULL AND normalized_username IS NULL)
        OR (username IS NOT NULL AND normalized_username = lower(username))
    );

CREATE INDEX idx_player_profiles_normalized_username
    ON player_profile.player_profiles (normalized_username);
