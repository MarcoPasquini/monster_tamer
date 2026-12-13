UPDATE player_profile.game_initializations
SET requested_profile_json = requested_profile_json - 'factionId'
WHERE requested_profile_json ? 'factionId';

DROP INDEX IF EXISTS player_profile.idx_player_profiles_faction_id;

ALTER TABLE player_profile.player_profiles
    DROP CONSTRAINT IF EXISTS fk_player_profiles_factions,
    DROP COLUMN IF EXISTS faction_id;

DROP TABLE IF EXISTS player_profile.factions;
