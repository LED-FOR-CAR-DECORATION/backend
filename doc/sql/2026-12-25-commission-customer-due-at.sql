-- Deadline promised to the customer while the designer fixes a draft that staff sent back (INTERNAL_REVISION_REQUIRED).
-- sla_due_at then holds the designer's own, earlier deadline. Run before deploying the backend.
ALTER TABLE commission ADD COLUMN IF NOT EXISTS customer_due_at TIMESTAMP(6) WITH TIME ZONE;

-- Drafts sent back before this release: keep the customer's date and give the designer the earlier one
-- (same rule as CommissionDeadlinePolicy.fixDueAt). Safe to re-run: it only touches rows without customer_due_at.
UPDATE commission
SET customer_due_at = sla_due_at,
    sla_due_at      = CASE
                          WHEN sla_due_at > NOW()
                              THEN GREATEST(sla_due_at - INTERVAL '24 hours', NOW() + (sla_due_at - NOW()) / 2)
                          ELSE sla_due_at
                      END
WHERE status = 'INTERNAL_REVISION_REQUIRED'
  AND customer_due_at IS NULL
  AND sla_due_at IS NOT NULL;
