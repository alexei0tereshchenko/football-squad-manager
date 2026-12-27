ALTER TABLE guests DROP CONSTRAINT IF EXISTS uq_guests_match_inviter_name;
CREATE UNIQUE INDEX uq_guests_match_inviter_name_lower
    ON guests (match_id, inviter_player_id, lower(name));
