-- V0113: Searching what is said in a course's videos. Caption files stay in storage; a background job copies their
-- text here as short passages, each with the second it starts at. A search only reads one course's passages, so
-- they need no text index.

CREATE TABLE IF NOT EXISTS lesson_caption_passages (
    caption_id integer NOT NULL REFERENCES lesson_captions(id) ON DELETE CASCADE,
    position integer NOT NULL,
    start_seconds integer NOT NULL CHECK (start_seconds >= 0),
    text text NOT NULL,
    PRIMARY KEY (caption_id, position)
);

-- The file the passages were made from; they count only while it is still the caption's file
ALTER TABLE lesson_captions ADD COLUMN IF NOT EXISTS indexed_ref text;
ALTER TABLE lesson_captions ADD COLUMN IF NOT EXISTS index_attempts integer NOT NULL DEFAULT 0;
ALTER TABLE lesson_captions ADD COLUMN IF NOT EXISTS index_after timestamptz NOT NULL DEFAULT now();
