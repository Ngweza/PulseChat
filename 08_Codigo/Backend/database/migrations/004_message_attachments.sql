BEGIN;

ALTER TABLE messages
    ADD COLUMN message_type VARCHAR(20) NOT NULL DEFAULT 'text';

ALTER TABLE messages
    DROP CONSTRAINT IF EXISTS messages_content_length;

ALTER TABLE messages
    ADD CONSTRAINT messages_message_type_valid
        CHECK (message_type IN ('text', 'attachment'));

ALTER TABLE messages
    ADD CONSTRAINT messages_content_length
        CHECK (
            (message_type = 'text'
                AND char_length(TRIM(content)) BETWEEN 1 AND 10000)
            OR
            (message_type = 'attachment'
                AND char_length(TRIM(content)) BETWEEN 0 AND 10000)
        );

CREATE TABLE message_attachments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id UUID NOT NULL
        REFERENCES messages(id) ON DELETE CASCADE,
    storage_key UUID NOT NULL UNIQUE,
    original_filename VARCHAR(255) NOT NULL,
    mime_type VARCHAR(127) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT message_attachments_filename_valid
        CHECK (char_length(TRIM(original_filename)) BETWEEN 1 AND 255),
    CONSTRAINT message_attachments_size_valid
        CHECK (size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT message_attachments_sha256_valid
        CHECK (sha256 ~ '^[0-9a-f]{64}$')
);

CREATE INDEX message_attachments_message_idx
    ON message_attachments (message_id, created_at);

COMMIT;
