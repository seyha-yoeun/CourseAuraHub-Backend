-- V0099: Signed-in devices. Each session row remembers which browser it came from (an HMAC of the device cookie
-- the frontend sets, never the raw value) and roughly where (city and country from the IP, when a GeoIP database
-- is configured), so the device list reads well and a sign-in from an unknown device can be emailed.

ALTER TABLE refresh_sessions ADD COLUMN IF NOT EXISTS device_hash varchar(64);
ALTER TABLE refresh_sessions ADD COLUMN IF NOT EXISTS location varchar(120);

-- "Has this account been used from this device before?" looks at every retained row, not only active ones
CREATE INDEX IF NOT EXISTS idx_refresh_sessions_user_device ON refresh_sessions (user_id, device_hash);
