-- V0109: An assignment can have a rubric: criteria with points, graded one by one. A graded submission keeps its own
-- copy of the criteria with the points given, so editing the rubric later doesn't change past grades.

ALTER TABLE assignments ADD COLUMN IF NOT EXISTS rubric jsonb NOT NULL DEFAULT '[]'::jsonb;

-- Null until graded with a rubric
ALTER TABLE assignment_submissions ADD COLUMN IF NOT EXISTS rubric_scores jsonb;
