-- Optional YouTube review video shown on the LED product page.
-- The dev profile creates this through ddl-auto; run it before deploying with the prod profile (ddl-auto=validate).
-- Safe to re-run.
ALTER TABLE product ADD COLUMN IF NOT EXISTS review_video_url VARCHAR(100);
