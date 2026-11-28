-- V0092: Voice messages: how long each recorded clip is, at most 5 minutes.

ALTER TABLE chat_attachments ADD COLUMN IF NOT EXISTS duration_ms integer;
ALTER TABLE chat_attachments ADD CONSTRAINT ck_chat_attachments_duration
    CHECK (duration_ms IS NULL OR duration_ms BETWEEN 0 AND 300000);
