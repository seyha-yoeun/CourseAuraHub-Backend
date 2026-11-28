-- V0091: Captions on chat attachments: a short line the sender writes about each file or picture.

ALTER TABLE chat_attachments ADD COLUMN IF NOT EXISTS caption text;
