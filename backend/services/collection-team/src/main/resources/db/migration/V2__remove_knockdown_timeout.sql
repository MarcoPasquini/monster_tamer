DROP INDEX IF EXISTS idx_owned_monsters_knockdown_until;

ALTER TABLE owned_monsters
    DROP CONSTRAINT chk_owned_monsters_knockdown_consistency;

ALTER TABLE owned_monsters
    DROP COLUMN knockdown_until;

ALTER TABLE owned_monsters
    ADD CONSTRAINT chk_owned_monsters_knockdown_consistency CHECK (
        (status = 'KNOCKED_DOWN' AND current_hp = 0)
        OR (status = 'AVAILABLE' AND current_hp > 0)
    );
