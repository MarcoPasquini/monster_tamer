ALTER TABLE monster_species
    ADD COLUMN ascii_art_key VARCHAR(255);

UPDATE monster_species
SET ascii_art_key = REGEXP_REPLACE(image_key, '\.(svg|png|webp)$', '.ascii.v1.json');

ALTER TABLE monster_species
    ALTER COLUMN ascii_art_key SET NOT NULL;

ALTER TABLE monster_species
    ADD CONSTRAINT chk_monster_species_ascii_art_key
        CHECK (ascii_art_key ~ '^species/[a-z0-9-]+\.ascii\.v[0-9]+\.json$');
