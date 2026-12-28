CREATE TABLE telegram_player_bindings (
    telegram_user_id BIGINT PRIMARY KEY,
    player_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_telegram_player_bindings_player UNIQUE (player_id)
);
