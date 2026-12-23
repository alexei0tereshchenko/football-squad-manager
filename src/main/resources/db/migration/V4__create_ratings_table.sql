CREATE TABLE ratings (
    id UUID PRIMARY KEY,
    match_id UUID NOT NULL,
    player_id UUID NOT NULL,
    rater_id UUID NOT NULL,
    finishing INTEGER,
    attack_progression INTEGER,
    defending INTEGER,
    goalkeeping INTEGER,
    comment VARCHAR(500),
    CONSTRAINT uq_ratings_match_player_rater UNIQUE (match_id, player_id, rater_id),
    CONSTRAINT ck_ratings_type_exclusive CHECK (
        (finishing IS NOT NULL AND attack_progression IS NOT NULL AND defending IS NOT NULL AND goalkeeping IS NULL)
        OR
        (finishing IS NULL AND attack_progression IS NULL AND defending IS NULL AND goalkeeping IS NOT NULL)
    ),
    CONSTRAINT ck_ratings_finishing_range CHECK (finishing IS NULL OR (finishing BETWEEN 1 AND 10)),
    CONSTRAINT ck_ratings_attack_progression_range CHECK (attack_progression IS NULL OR (attack_progression BETWEEN 1 AND 10)),
    CONSTRAINT ck_ratings_defending_range CHECK (defending IS NULL OR (defending BETWEEN 1 AND 10)),
    CONSTRAINT ck_ratings_goalkeeping_range CHECK (goalkeeping IS NULL OR (goalkeeping BETWEEN 1 AND 10))
);
CREATE INDEX idx_ratings_match_id ON ratings (match_id);
CREATE INDEX idx_ratings_player_id ON ratings (player_id);
CREATE INDEX idx_ratings_rater_id ON ratings (rater_id);
