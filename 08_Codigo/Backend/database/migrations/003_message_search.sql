BEGIN;

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS messages_content_trgm_idx
    ON messages
    USING GIN (content gin_trgm_ops)
    WHERE deleted_at IS NULL;

COMMIT;
