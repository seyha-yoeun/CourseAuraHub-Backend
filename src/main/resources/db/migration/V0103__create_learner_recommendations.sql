-- V0103: Each learner's recommendations, ranked nightly by RecommendationPrecomputeJob. Reads still drop courses the
-- learner has since enrolled in or saved, unpublished ones and ones whose prerequisites they haven't met.

CREATE TABLE IF NOT EXISTS learner_recommendations (
    student_id integer NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    course_id integer NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    rank integer NOT NULL,
    computed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (student_id, course_id)
);

CREATE INDEX IF NOT EXISTS idx_learner_recommendations_rank ON learner_recommendations (student_id, rank);

-- Trending courses count lessons completed in the last days
CREATE INDEX IF NOT EXISTS idx_lesson_progress_completed_at ON lesson_progress (completed_at);
