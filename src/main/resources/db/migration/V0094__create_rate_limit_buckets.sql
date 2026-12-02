-- V0094: Rate limit buckets shared by every app instance, so a limit means the same with one server or ten.
-- One row per limited key (a SHA-256 hash, never a raw address or user id). Rows are throwaway state: the table is
-- UNLOGGED (no WAL, emptied after a crash, which only resets the limits), and idle rows are deleted daily.

CREATE UNLOGGED TABLE IF NOT EXISTS rate_limit_buckets (
    bucket_key text PRIMARY KEY,
    -- Tokens left after the last request; refilled continuously up to the rule's capacity
    tokens double precision NOT NULL,
    refilled_at timestamptz NOT NULL,
    -- Whether the last request was let through
    allowed boolean NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_rate_limit_buckets_refilled ON rate_limit_buckets (refilled_at);
