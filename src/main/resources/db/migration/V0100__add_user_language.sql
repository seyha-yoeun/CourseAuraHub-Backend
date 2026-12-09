-- V0100: Each person's language for emails and notifications. Null follows the platform default
-- (platform_settings.default_language), so changing the default reaches everyone who never chose.

ALTER TABLE users ADD COLUMN IF NOT EXISTS language varchar(5);
ALTER TABLE users DROP CONSTRAINT IF EXISTS ck_users_language;
ALTER TABLE users ADD CONSTRAINT ck_users_language CHECK (language IS NULL OR language IN ('en', 'km'));
