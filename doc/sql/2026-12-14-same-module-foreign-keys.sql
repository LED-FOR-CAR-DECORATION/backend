-- Database-level foreign keys for the same-module references that were only enforced in code.
-- The dev profile gets these from the entities through ddl-auto=create;
-- run this before deploying with the prod profile (ddl-auto=validate does not add constraints).
--
-- Cross-module references (to iam customers/employees, store products, character versions, ...)
-- stay plain ids on purpose. Polymorphic columns cannot have one FK and are left out too:
-- commission_message.sender_id (customer or employee) and payment_transaction.order_id
-- (holds an order id or a commission id, depending on the payment target).
--
-- Safe to re-run: a constraint that already exists is skipped.
-- If any orphaned row exists the whole script aborts before adding anything and lists the
-- offending columns; fix or delete those rows first, then run it again.

BEGIN;

CREATE TEMP TABLE fk_spec (
    tbl     TEXT,
    col     TEXT,
    ref_tbl TEXT,
    ref_col TEXT,
    fk_name TEXT
) ON COMMIT DROP;

INSERT INTO fk_spec VALUES
    -- commerce
    ('customer_subscription',       'order_item_id',          'order_item',                  'order_item_id',       'fk_customer_subscription_order_item'),
    ('owned_character',             'order_item_id',          'order_item',                  'order_item_id',       'fk_owned_character_order_item'),
    -- commission
    ('commission_attachment',       'commission_id',          'commission',                  'commission_id',       'fk_commission_attachment_commission'),
    ('commission_message',          'commission_id',          'commission',                  'commission_id',       'fk_commission_message_commission'),
    ('commission_revision_request', 'commission_id',          'commission',                  'commission_id',       'fk_commission_revision_request_commission'),
    ('commission_revision_request', 'message_id',             'commission_message',          'message_id',          'fk_commission_revision_request_message'),
    ('commission_submission',       'commission_id',          'commission',                  'commission_id',       'fk_commission_submission_commission'),
    ('commission_submission',       'revision_request_id',    'commission_revision_request', 'revision_request_id', 'fk_commission_submission_revision_request'),
    ('commission',                  'approved_submission_id', 'commission_submission',       'submission_id',       'fk_commission_approved_submission'),
    ('commission_price_config',     'depends_on_option_id',   'commission_price_option',     'option_id',           'fk_commission_price_config_depends_on_option'),
    -- device
    ('firmware_ota_session',        'led_instance_id',        'led_instance',                'instance_id',         'fk_firmware_ota_session_led_instance'),
    ('firmware_ota_session',        'firmware_id',            'firmware_version',            'firmware_id',         'fk_firmware_ota_session_firmware'),
    ('firmware_version',            'model_id',               'led_model',                   'model_id',            'fk_firmware_version_model'),
    ('led_instance',                'model_id',               'led_model',                   'model_id',            'fk_led_instance_model'),
    ('led_instance',                'current_firmware_id',    'firmware_version',            'firmware_id',         'fk_led_instance_current_firmware'),
    -- iam
    ('user_address',                'customer_id',            'customer',                    'account_id',          'fk_user_address_customer'),
    ('refresh_tokens',              'account_id',             'user_account',                'account_id',          'fk_refresh_tokens_account'),
    -- store
    ('bundle',                      'product_id',             'product',                     'product_id',          'fk_bundle_product'),
    ('subscription_detail',         'product_id',             'product',                     'product_id',          'fk_subscription_detail_product');

-- 1. Orphan check: abort if any non-null id points at a missing row.
DO $$
DECLARE
    s        RECORD;
    v_count  BIGINT;
    v_report TEXT := '';
BEGIN
    FOR s IN SELECT * FROM fk_spec LOOP
        EXECUTE format(
            'SELECT count(*) FROM %s c WHERE c.%I IS NOT NULL
               AND NOT EXISTS (SELECT 1 FROM %s p WHERE p.%I = c.%I)',
            s.tbl, s.col, s.ref_tbl, s.ref_col, s.col)
        INTO v_count;
        IF v_count > 0 THEN
            v_report := v_report || format(E'\n  %s.%s -> %s.%s: %s orphan row(s)',
                                           s.tbl, s.col, s.ref_tbl, s.ref_col, v_count);
        END IF;
    END LOOP;
    IF v_report <> '' THEN
        RAISE EXCEPTION 'Orphaned references found, no constraint was added:%', v_report;
    END IF;
END $$;

-- 2. Add each constraint that does not exist yet.
DO $$
DECLARE
    s RECORD;
BEGIN
    FOR s IN SELECT * FROM fk_spec LOOP
        IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = s.fk_name) THEN
            RAISE NOTICE 'skip %, already exists', s.fk_name;
            CONTINUE;
        END IF;
        EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I FOREIGN KEY (%I) REFERENCES %s (%I)',
                       s.tbl, s.fk_name, s.col, s.ref_tbl, s.ref_col);
        RAISE NOTICE 'added %', s.fk_name;
    END LOOP;
END $$;

COMMIT;
