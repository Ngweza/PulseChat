BEGIN;

CREATE TABLE IF NOT EXISTS message_reactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    message_id UUID NOT NULL
        REFERENCES messages(id) ON DELETE CASCADE,

    user_id UUID NOT NULL
        REFERENCES users(id) ON DELETE CASCADE,

    emoji VARCHAR(32) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT message_reactions_emoji_not_empty
        CHECK (char_length(TRIM(emoji)) BETWEEN 1 AND 32),

    CONSTRAINT message_reactions_unique
        UNIQUE (message_id, user_id, emoji)
);

CREATE INDEX IF NOT EXISTS message_reactions_message_idx
    ON message_reactions (message_id, created_at);

CREATE INDEX IF NOT EXISTS message_reactions_user_idx
    ON message_reactions (user_id);

COMMIT;
