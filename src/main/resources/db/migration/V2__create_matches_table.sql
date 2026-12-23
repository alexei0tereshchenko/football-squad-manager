CREATE TABLE matches (
    id UUID PRIMARY KEY,
    scheduled_at TIMESTAMP NOT NULL,
    location VARCHAR(255),
    max_players INTEGER CHECK (max_players IS NULL OR max_players > 0),
    status VARCHAR(32) NOT NULL CHECK (status IN ('SCHEDULED', 'CANCELLED')),
    cancellation_reason VARCHAR(255)
);
