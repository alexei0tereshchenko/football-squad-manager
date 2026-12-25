CREATE TABLE squads (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL,
    CONSTRAINT uq_squads_match_id UNIQUE (match_id)
);

CREATE TABLE squad_team_a_players (
    squad_id UUID NOT NULL REFERENCES squads(id) ON DELETE CASCADE,
    player_id UUID NOT NULL,
    position INTEGER NOT NULL,
    PRIMARY KEY (squad_id, player_id),
    CONSTRAINT uq_squad_team_a_squad_position UNIQUE (squad_id, position)
);

CREATE TABLE squad_team_b_players (
    squad_id UUID NOT NULL REFERENCES squads(id) ON DELETE CASCADE,
    player_id UUID NOT NULL,
    position INTEGER NOT NULL,
    PRIMARY KEY (squad_id, player_id),
    CONSTRAINT uq_squad_team_b_squad_position UNIQUE (squad_id, position)
);
