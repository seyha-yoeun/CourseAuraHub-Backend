-- V0108: Anyone signed in can follow an instructor, and hears when that instructor publishes a course or schedules
-- a live class.

CREATE TABLE IF NOT EXISTS instructor_follows (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    instructor_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, instructor_id),
    CHECK (user_id <> instructor_id)
);

CREATE INDEX IF NOT EXISTS idx_instructor_follows_instructor ON instructor_follows (instructor_id);
