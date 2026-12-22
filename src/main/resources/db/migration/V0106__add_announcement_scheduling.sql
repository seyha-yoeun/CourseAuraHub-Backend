-- V0106: Announcements can be drafts or scheduled. Only SENT ones reach learners; a scheduled one is sent at
-- publish_at by a job. Everything already there was sent when it was created.

ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS status text NOT NULL DEFAULT 'SENT';
ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS publish_at timestamptz;
ALTER TABLE course_announcements ADD COLUMN IF NOT EXISTS sent_at timestamptz;

ALTER TABLE course_announcements DROP CONSTRAINT IF EXISTS course_announcements_status_check;
ALTER TABLE course_announcements ADD CONSTRAINT course_announcements_status_check
    CHECK (status IN ('DRAFT', 'SCHEDULED', 'SENT'));
ALTER TABLE course_announcements DROP CONSTRAINT IF EXISTS course_announcements_scheduled_check;
ALTER TABLE course_announcements ADD CONSTRAINT course_announcements_scheduled_check
    CHECK (status <> 'SCHEDULED' OR publish_at IS NOT NULL);

UPDATE course_announcements SET sent_at = created_at WHERE status = 'SENT' AND sent_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_course_announcements_due ON course_announcements (publish_at) WHERE status = 'SCHEDULED';
CREATE INDEX IF NOT EXISTS idx_course_announcements_sent
    ON course_announcements (course_id, sent_at DESC) WHERE status = 'SENT';
