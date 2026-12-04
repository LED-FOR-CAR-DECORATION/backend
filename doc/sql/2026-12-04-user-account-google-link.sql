-- Google account linking. The dev profile creates these through ddl-auto=update;
-- run this before deploying with the prod profile (ddl-auto=validate).
ALTER TABLE user_account ADD COLUMN IF NOT EXISTS google_subject VARCHAR(255);
ALTER TABLE user_account ADD COLUMN IF NOT EXISTS google_login_disabled BOOLEAN;
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_account_google_subject ON user_account (google_subject);
