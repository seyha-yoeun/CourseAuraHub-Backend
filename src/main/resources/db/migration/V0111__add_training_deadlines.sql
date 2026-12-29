-- V0111: Assigned training. A seat can carry a deadline; the member is reminded once before it and once after it.
-- Moving the deadline clears both marks, so the new date is reminded again.

ALTER TABLE organization_seat_assignments
    ADD COLUMN IF NOT EXISTS due_at timestamptz,
    ADD COLUMN IF NOT EXISTS due_soon_notified_at timestamptz,
    ADD COLUMN IF NOT EXISTS overdue_notified_at timestamptz;

-- The reminder job looks only at deadlines it hasn't finished with
CREATE INDEX IF NOT EXISTS idx_seat_assignments_due
    ON organization_seat_assignments(due_at) WHERE due_at IS NOT NULL AND overdue_notified_at IS NULL;
