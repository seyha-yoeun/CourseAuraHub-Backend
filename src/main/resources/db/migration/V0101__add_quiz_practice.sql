-- V0101: Practice mode. Learners take ungraded rounds of a quiz, drawn at random from its questions, as often as
-- they like. OFF: never. AFTER_PASS (the default): once they've passed, when the answers are no secret. ALWAYS:
-- from the start, with the correct answers hidden until they pass.

ALTER TABLE lessons ADD COLUMN IF NOT EXISTS quiz_practice text NOT NULL DEFAULT 'AFTER_PASS';
ALTER TABLE lessons DROP CONSTRAINT IF EXISTS ck_lessons_quiz_practice;
ALTER TABLE lessons ADD CONSTRAINT ck_lessons_quiz_practice CHECK (quiz_practice IN ('OFF', 'AFTER_PASS', 'ALWAYS'));
