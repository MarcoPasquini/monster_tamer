UPDATE player_profile.avatars
SET image_key = CASE code
    WHEN 'tamer-ember' THEN 'avatars/tamer-ember.png'
    WHEN 'tamer-tide' THEN 'avatars/tamer-tide.png'
    WHEN 'tamer-grove' THEN 'avatars/tamer-grove.png'
    WHEN 'tamer-volt' THEN 'avatars/tamer-volt.png'
    WHEN 'tamer-stone' THEN 'avatars/tamer-stone.png'
    WHEN 'tamer-frost' THEN 'avatars/tamer-frost.png'
    ELSE image_key
END
WHERE code IN ('tamer-ember', 'tamer-tide', 'tamer-grove', 'tamer-volt', 'tamer-stone', 'tamer-frost');
