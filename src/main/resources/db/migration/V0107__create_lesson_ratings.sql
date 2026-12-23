-- V0107: Learners rate a lesson helpful or not, with an optional reason and comment when it wasn't, so instructors
-- can see which lessons need work. One rating per learner and lesson; changing it replaces it.

CREATE TABLE IF NOT EXISTS lesson_ratings (
    student_id integer NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    lesson_id integer NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
    helpful boolean NOT NULL,
    reason text CHECK (reason IN ('UNCLEAR', 'TOO_FAST', 'TOO_SLOW', 'OUTDATED', 'BROKEN', 'OTHER')),
    comment text CHECK (char_length(comment) <= 500),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (student_id, lesson_id),
    -- Reasons explain a thumbs down only
    CHECK (helpful = false OR reason IS NULL)
);

CREATE INDEX IF NOT EXISTS idx_lesson_ratings_lesson ON lesson_ratings (lesson_id);
