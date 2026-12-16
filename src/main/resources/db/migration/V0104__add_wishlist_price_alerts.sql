-- V0104: Wishlist price-drop alerts. When a sale starts, the learners who saved the course are told once, and the
-- sale remembers that it was announced. Learners can turn the alerts off.

ALTER TABLE course_discounts ADD COLUMN IF NOT EXISTS wishlist_notified_at timestamptz;
ALTER TABLE students ADD COLUMN IF NOT EXISTS price_alerts_enabled boolean NOT NULL DEFAULT true;

-- Sales that started before this release are not announced late
UPDATE course_discounts SET wishlist_notified_at = now() WHERE starts_at <= now() AND wishlist_notified_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_course_discounts_unannounced ON course_discounts (starts_at)
    WHERE active AND wishlist_notified_at IS NULL;
