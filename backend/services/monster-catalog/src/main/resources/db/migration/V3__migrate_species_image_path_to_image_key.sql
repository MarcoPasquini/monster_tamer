ALTER TABLE monster_species
    DROP CONSTRAINT chk_monster_species_image_path;

ALTER TABLE monster_species
    RENAME COLUMN image_path TO image_key;

UPDATE monster_species
SET image_key = LTRIM(image_key, '/')
WHERE image_key LIKE '/%';

ALTER TABLE monster_species
    ADD CONSTRAINT chk_monster_species_image_key CHECK (image_key ~ '^species/[a-z0-9-]+\.(svg|png|webp)$');
