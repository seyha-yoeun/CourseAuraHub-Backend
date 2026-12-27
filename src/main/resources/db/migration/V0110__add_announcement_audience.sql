-- V0110: An announcement can go to part of a course: learners who went quiet, haven't started, are stuck on a lesson,
-- or finished without leaving a review. Who is in the group is decided when it is sent, and recorded, so only they
-- see it in the course.

ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS audience text NOT NULL DEFAULT 'ALL';
-- Days without activity, for INACTIVE and STUCK
ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS audience_days integer;
-- For STUCK. Null again if the lesson is deleted; the announcement then can't go out until another is picked
ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS audience_lesson_id integer
    REFERENCES lessons(id) ON DELETE SET NULL;
-- How many learners it was sent to; null for ones sent before this was counted
ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS recipient_count integer;

ALTER TABLE course_announcements DROP CONSTRAINT IF EXISTS course_announcements_audience_check;
ALTER TABLE course_announcements ADD CONSTRAINT course_announcements_audience_check
    CHECK (audience IN ('ALL', 'INACTIVE', 'NOT_STARTED', 'STUCK', 'FINISHED_NO_REVIEW'));
ALTER TABLE course_announcements DROP CONSTRAINT IF EXISTS course_announcements_audience_days_check;
ALTER TABLE course_announcements ADD CONSTRAINT course_announcements_audience_days_check
    CHECK (audience_days BETWEEN 1 AND 365);

CREATE INDEX IF NOT EXISTS idx_course_announcements_audience_lesson
    ON course_announcements (audience_lesson_id) WHERE audience_lesson_id IS NOT NULL;

-- Only for announcements to a group; one to ALL is for everyone enrolled, now or later
CREATE TABLE IF NOT EXISTS course_announcement_recipients (
    announcement_id bigint NOT NULL REFERENCES course_announcements(id) ON DELETE CASCADE,
    student_id integer NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    PRIMARY KEY (announcement_id, student_id)
);

CREATE INDEX IF NOT EXISTS idx_course_announcement_recipients_student ON course_announcement_recipients (student_id);
