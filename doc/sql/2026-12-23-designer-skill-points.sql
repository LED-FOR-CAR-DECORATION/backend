-- Skill points a designer put into each criterion.
-- The dev profile creates the column through ddl-auto; run it before deploying with the prod profile (ddl-auto=validate).
-- Needs 2026-12-22-design-criteria-and-watermark.sql to have been run. Safe to re-run.

-- Criteria ticked before points existed count as one point each.
ALTER TABLE designer_criterion ADD COLUMN IF NOT EXISTS points INTEGER NOT NULL DEFAULT 1;
