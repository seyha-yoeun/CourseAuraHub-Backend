-- V0105: Abandoned cart reminders. A learner whose cart has sat untouched for a day hears about it once, and at most
-- once a week; students.cart_reminded_at is when they were last reminded.

ALTER TABLE students ADD COLUMN IF NOT EXISTS cart_reminded_at timestamptz;

CREATE INDEX IF NOT EXISTS idx_cart_items_student_added ON cart_items (student_id, added_at);
