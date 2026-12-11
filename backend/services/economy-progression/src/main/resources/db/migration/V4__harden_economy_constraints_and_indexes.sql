ALTER TABLE wallet_transactions
    DROP CONSTRAINT IF EXISTS chk_wallet_transactions_daily_bonus_amount,
    ADD CONSTRAINT chk_wallet_transactions_amount_non_zero
        CHECK (amount_coins <> 0),
    ADD CONSTRAINT chk_wallet_transactions_sign
        CHECK (
            (transaction_type IN ('DAILY_BONUS', 'PURCHASE_REVERSAL') AND amount_coins > 0)
            OR (transaction_type IN ('POTION_PURCHASE', 'LEVEL_UPGRADE_PURCHASE') AND amount_coins < 0)
            OR transaction_type NOT IN ('DAILY_BONUS', 'PURCHASE_REVERSAL', 'POTION_PURCHASE', 'LEVEL_UPGRADE_PURCHASE')
        );

DROP INDEX IF EXISTS idx_daily_bonus_claims_player_date;

ALTER TABLE purchase_operations
    DROP CONSTRAINT IF EXISTS chk_purchase_operations_healing_result,
    ADD CONSTRAINT chk_purchase_operations_healing_result
        CHECK (
            (healed_amount_hp IS NULL AND current_hp IS NULL AND max_hp IS NULL)
            OR (
                healed_amount_hp IS NOT NULL
                AND current_hp IS NOT NULL
                AND max_hp IS NOT NULL
                AND healed_amount_hp >= 0
                AND current_hp > 0
                AND max_hp >= current_hp
            )
        );

ALTER TABLE upgrade_purchase_operations
    DROP CONSTRAINT IF EXISTS chk_upgrade_purchase_operations_levels,
    ADD CONSTRAINT chk_upgrade_purchase_operations_levels
        CHECK (
            (expected_level IS NULL AND new_level IS NULL)
            OR (
                expected_level IS NOT NULL
                AND expected_level > 0
                AND (new_level IS NULL OR new_level = expected_level + 1)
            )
        );
