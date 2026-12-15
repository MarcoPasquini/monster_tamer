ALTER TABLE encounter_history_entries
    ALTER COLUMN coins_earned TYPE BIGINT,
    ALTER COLUMN base_coins TYPE BIGINT,
    ALTER COLUMN duplicate_bonus_coins TYPE BIGINT;
