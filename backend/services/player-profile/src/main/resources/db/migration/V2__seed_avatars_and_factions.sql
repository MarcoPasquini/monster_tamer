INSERT INTO player_profile.avatars (id, code, name, image_key, active, sort_order, created_at)
VALUES
    ('61111111-1111-4111-8111-000000000001', 'tamer-ember', 'Ember Tamer', 'avatars/tamer-ember', TRUE, 1, '2026-01-01T00:00:00Z'),
    ('61111111-1111-4111-8111-000000000002', 'tamer-tide', 'Tide Tamer', 'avatars/tamer-tide', TRUE, 2, '2026-01-01T00:00:00Z'),
    ('61111111-1111-4111-8111-000000000003', 'tamer-grove', 'Grove Tamer', 'avatars/tamer-grove', TRUE, 3, '2026-01-01T00:00:00Z'),
    ('61111111-1111-4111-8111-000000000004', 'tamer-volt', 'Volt Tamer', 'avatars/tamer-volt', TRUE, 4, '2026-01-01T00:00:00Z'),
    ('61111111-1111-4111-8111-000000000005', 'tamer-stone', 'Stone Tamer', 'avatars/tamer-stone', TRUE, 5, '2026-01-01T00:00:00Z'),
    ('61111111-1111-4111-8111-000000000006', 'tamer-frost', 'Frost Tamer', 'avatars/tamer-frost', TRUE, 6, '2026-01-01T00:00:00Z')
ON CONFLICT (id) DO NOTHING;

INSERT INTO player_profile.factions (id, code, name, description, affinity_element, active, sort_order, created_at)
VALUES
    ('62222222-2222-4222-8222-000000000001', 'ember-order', 'Ember Order', 'A bold guild of tamers forged by flame and offensive momentum.', 'FIRE', TRUE, 1, '2026-01-01T00:00:00Z'),
    ('62222222-2222-4222-8222-000000000002', 'tide-guild', 'Tide Guild', 'A resilient coalition valuing balance, endurance, and adaptability.', 'WATER', TRUE, 2, '2026-01-01T00:00:00Z'),
    ('62222222-2222-4222-8222-000000000003', 'verdant-circle', 'Verdant Circle', 'Guardians of natural harmony focused on steady growth and strategy.', 'GRASS', TRUE, 3, '2026-01-01T00:00:00Z'),
    ('62222222-2222-4222-8222-000000000004', 'storm-vanguard', 'Storm Vanguard', 'Swift tacticians who strike first with precision and speed.', 'ELECTRIC', TRUE, 4, '2026-01-01T00:00:00Z')
ON CONFLICT (id) DO NOTHING;
