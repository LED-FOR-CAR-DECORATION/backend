-- Profile cover image (PUT /api/users/me/cover). The dev profile creates these through ddl-auto;
-- run this before deploying with the prod profile (ddl-auto=validate).
ALTER TABLE customer ADD COLUMN IF NOT EXISTS cover_url VARCHAR(255);
ALTER TABLE employee ADD COLUMN IF NOT EXISTS cover_url VARCHAR(255);
