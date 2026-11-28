-- V0093: Forwarded chat messages remember where they first came from: the original message and its author.
-- Both are cleared when that message or person is gone; the forwarded copy (and its copied files) stays.

ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS forwarded_from_message_id integer
    REFERENCES chat_messages (id) ON DELETE SET NULL;
ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS forwarded_from_sender_id uuid
    REFERENCES users (id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_chat_messages_forwarded_from_sender
    ON chat_messages (forwarded_from_sender_id) WHERE forwarded_from_sender_id IS NOT NULL;
