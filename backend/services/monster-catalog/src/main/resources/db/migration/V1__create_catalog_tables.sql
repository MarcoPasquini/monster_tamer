CREATE TABLE monster_species (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    element_type VARCHAR(16) NOT NULL,
    description VARCHAR(500) NOT NULL,
    image_path VARCHAR(255) NOT NULL,
    base_hp INTEGER NOT NULL,
    base_attack INTEGER NOT NULL,
    base_speed INTEGER NOT NULL,
    CONSTRAINT uq_monster_species_code UNIQUE (code),
    CONSTRAINT uq_monster_species_name UNIQUE (name),
    CONSTRAINT chk_monster_species_code CHECK (code ~ '^[a-z0-9-]{2,64}$'),
    CONSTRAINT chk_monster_species_element_type CHECK (
        element_type IN ('FIRE', 'WATER', 'GRASS', 'ELECTRIC', 'EARTH', 'ICE', 'NORMAL')
    ),
    CONSTRAINT chk_monster_species_image_path CHECK (image_path ~ '^/species/[a-z0-9-]+\.(svg|png|webp)$'),
    CONSTRAINT chk_monster_species_base_hp CHECK (base_hp > 0),
    CONSTRAINT chk_monster_species_base_attack CHECK (base_attack > 0),
    CONSTRAINT chk_monster_species_base_speed CHECK (base_speed > 0)
);

CREATE INDEX idx_monster_species_element_type ON monster_species (element_type);

CREATE TABLE abilities (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    element_type VARCHAR(16) NOT NULL,
    power INTEGER NOT NULL,
    accuracy INTEGER NOT NULL,
    description VARCHAR(500) NOT NULL,
    CONSTRAINT uq_abilities_code UNIQUE (code),
    CONSTRAINT uq_abilities_name UNIQUE (name),
    CONSTRAINT chk_abilities_code CHECK (code ~ '^[a-z0-9-]{2,64}$'),
    CONSTRAINT chk_abilities_element_type CHECK (
        element_type IN ('FIRE', 'WATER', 'GRASS', 'ELECTRIC', 'EARTH', 'ICE', 'NORMAL')
    ),
    CONSTRAINT chk_abilities_power CHECK (power > 0),
    CONSTRAINT chk_abilities_accuracy CHECK (accuracy BETWEEN 1 AND 100)
);

CREATE INDEX idx_abilities_element_type ON abilities (element_type);

CREATE TABLE species_abilities (
    species_id UUID NOT NULL,
    ability_id UUID NOT NULL,
    slot_order INTEGER NOT NULL,
    PRIMARY KEY (species_id, ability_id),
    CONSTRAINT uq_species_abilities_slot UNIQUE (species_id, slot_order),
    CONSTRAINT chk_species_abilities_slot_order CHECK (slot_order >= 1),
    CONSTRAINT fk_species_abilities_monster_species FOREIGN KEY (species_id) REFERENCES monster_species (id) ON DELETE CASCADE,
    CONSTRAINT fk_species_abilities_abilities FOREIGN KEY (ability_id) REFERENCES abilities (id) ON DELETE CASCADE
);

CREATE TABLE type_effectiveness (
    attacking_type VARCHAR(16) NOT NULL,
    defending_type VARCHAR(16) NOT NULL,
    multiplier NUMERIC(4, 2) NOT NULL,
    PRIMARY KEY (attacking_type, defending_type),
    CONSTRAINT chk_type_effectiveness_attacking_type CHECK (
        attacking_type IN ('FIRE', 'WATER', 'GRASS', 'ELECTRIC', 'EARTH', 'ICE', 'NORMAL')
    ),
    CONSTRAINT chk_type_effectiveness_defending_type CHECK (
        defending_type IN ('FIRE', 'WATER', 'GRASS', 'ELECTRIC', 'EARTH', 'ICE', 'NORMAL')
    ),
    CONSTRAINT chk_type_effectiveness_multiplier CHECK (multiplier IN (0.50, 1.00, 2.00))
);
