ALTER TABLE guests
    ADD CONSTRAINT uq_guests_match_inviter_name UNIQUE (match_id, inviter_player_id, name);

ALTER TABLE attendances
    ADD CONSTRAINT fk_attendances_match_id FOREIGN KEY (match_id) REFERENCES matches(id) ON DELETE CASCADE;

ALTER TABLE guests
    ADD CONSTRAINT fk_guests_match_id FOREIGN KEY (match_id) REFERENCES matches(id) ON DELETE CASCADE;
