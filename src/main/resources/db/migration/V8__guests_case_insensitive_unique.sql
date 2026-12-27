-- Keep one row per case-insensitive guest name (lowest id), delete duplicates,
-- then enforce case-insensitive uniqueness.
DELETE FROM guests
WHERE id IN (
    SELECT id FROM (
        SELECT id,
               row_number() OVER (
                   PARTITION BY match_id, inviter_player_id, lower(name)
                   ORDER BY id
               ) AS rn
        FROM guests
    ) t
    WHERE rn > 1
);

DROP INDEX IF EXISTS uq_guests_match_inviter_name_lower;
ALTER TABLE guests DROP CONSTRAINT IF EXISTS uq_guests_match_inviter_name;
CREATE UNIQUE INDEX uq_guests_match_inviter_name_lower
    ON guests (match_id, inviter_player_id, lower(name));
