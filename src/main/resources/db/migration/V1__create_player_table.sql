CREATE TABLE players (
                        id UUID PRIMARY KEY,
                        first_name VARCHAR(255) NOT NULL,
                        last_name VARCHAR(255) NOT NULL,
                        telegram_username VARCHAR(255)
);
CREATE UNIQUE INDEX idx_players_telegram_username ON players (telegram_username);