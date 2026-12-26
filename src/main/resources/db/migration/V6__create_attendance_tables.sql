CREATE TABLE attendances (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL,
    player_id UUID NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('GOING', 'NOT_GOING')),
    CONSTRAINT uq_attendances_match_player UNIQUE (match_id, player_id)
);
CREATE INDEX idx_attendances_match_id ON attendances (match_id);
CREATE INDEX idx_attendances_player_id ON attendances (player_id);

CREATE TABLE guests (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL,
    inviter_player_id UUID NOT NULL,
    name VARCHAR(255) NOT NULL
);
CREATE INDEX idx_guests_match_id ON guests (match_id);
CREATE INDEX idx_guests_inviter_player_id ON guests (inviter_player_id);
