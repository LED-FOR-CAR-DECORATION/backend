-- Return inspection fields for DELIVERY_FAILED handling + order status CHECK sync.
-- The dev profile creates new columns through ddl-auto=update;
-- run this before deploying with the prod profile (ddl-auto=validate) or to update existing PostgreSQL CHECK constraints.

ALTER TABLE order_delivery ADD COLUMN IF NOT EXISTS return_inspected_at TIMESTAMPTZ;
ALTER TABLE order_delivery ADD COLUMN IF NOT EXISTS return_inspection_note VARCHAR(500);

DO $$
DECLARE
    r RECORD;
BEGIN
    FOR r IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = '"order"'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%status%'
    LOOP
        EXECUTE format('ALTER TABLE "order" DROP CONSTRAINT %I', r.conname);
    END LOOP;
END $$;

ALTER TABLE "order" ADD CONSTRAINT order_status_check CHECK (
    status IN (
        'PENDING_PAYMENT',
        'PROCESSING',
        'PARTIALLY_FULFILLED',
        'SHIPPING',
        'DELIVERED',
        'COMPLETED',
        'DELIVERY_FAILED',
        'REFUND',
        'REFUNDED',
        'CANCELED'
    )
);
