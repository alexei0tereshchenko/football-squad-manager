CREATE TABLE telegram_match_chats (
    match_id UUID PRIMARY KEY,
    chat_id BIGINT NOT NULL,
    poll_message_id INTEGER,
    reminder_sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
