-- DEV/TEST ONLY. Never run against prod.
--
-- Puts one LED instance back to IN_STOCK and deletes every order it was fulfilled into,
-- so the "customer buys -> staff links unit -> delivered -> customer scans QR (claim)" flow
-- can be replayed with the same physical unit / printed QR.
--
-- Usage: set v_serial below (or use v_instance_id), then run the whole file.
-- The QR payload stays valid: it only signs serial + MAC, which are untouched.

DO $$
DECLARE
    v_serial      VARCHAR := 'LMT-64X32-SEED-0003';  -- <== change me
    v_instance_id BIGINT;
    v_model_id    BIGINT;
    v_order_ids   BIGINT[];
    v_item_ids    BIGINT[];
    v_units       INT;
BEGIN
    SELECT instance_id, model_id INTO v_instance_id, v_model_id
    FROM led_instance
    WHERE serial_number = v_serial;

    IF v_instance_id IS NULL THEN
        RAISE EXCEPTION 'No led_instance with serial_number %', v_serial;
    END IF;

    -- Orders this unit was linked into (normally just one).
    SELECT array_agg(DISTINCT oi.order_id) INTO v_order_ids
    FROM order_item_fulfillment f
    JOIN order_item oi ON oi.order_item_id = f.order_item_id
    WHERE f.instance_id = v_instance_id;

    IF v_order_ids IS NOT NULL THEN
        SELECT array_agg(order_item_id) INTO v_item_ids
        FROM order_item
        WHERE order_id = ANY (v_order_ids);

        -- Other LED units fulfilled into the same order(s) are released too, otherwise their
        -- fulfillment rows would block the order delete. Each linked unit was one unit of stock.
        UPDATE led_model m
        SET stock_quantity = m.stock_quantity + x.units,
            updated_at     = now()
        FROM (
            SELECT li.model_id, count(*) AS units
            FROM order_item_fulfillment f
            JOIN led_instance li ON li.instance_id = f.instance_id
            WHERE f.order_item_id = ANY (v_item_ids)
            GROUP BY li.model_id
        ) x
        WHERE m.model_id = x.model_id;

        UPDATE led_instance
        SET status              = 'IN_STOCK',
            owner_customer_id   = NULL,
            device_name         = NULL,
            bound_at            = NULL,
            warranty_expires_at = NULL,
            updated_at          = now()
        WHERE instance_id IN (
            SELECT instance_id FROM order_item_fulfillment WHERE order_item_id = ANY (v_item_ids)
        );

        GET DIAGNOSTICS v_units = ROW_COUNT;

        -- Everything the purchase created, children first.
        DELETE FROM order_item_fulfillment WHERE order_item_id = ANY (v_item_ids);
        DELETE FROM owned_character        WHERE order_item_id = ANY (v_item_ids);
        DELETE FROM customer_subscription  WHERE order_item_id = ANY (v_item_ids);
        DELETE FROM warranty_ticket        WHERE order_item_id = ANY (v_item_ids);
        DELETE FROM payment_transaction    WHERE order_id      = ANY (v_order_ids);
        DELETE FROM order_delivery         WHERE order_id      = ANY (v_order_ids);
        DELETE FROM order_item             WHERE order_id      = ANY (v_order_ids);
        DELETE FROM "order"                WHERE order_id      = ANY (v_order_ids);

        RAISE NOTICE 'Deleted orders %, released % LED unit(s) to IN_STOCK', v_order_ids, v_units;
    ELSE
        -- Not linked to any order (e.g. manually bound). Just clear the binding; stock untouched.
        UPDATE led_instance
        SET status              = 'IN_STOCK',
            owner_customer_id   = NULL,
            device_name         = NULL,
            bound_at            = NULL,
            warranty_expires_at = NULL,
            updated_at          = now()
        WHERE instance_id = v_instance_id;

        RAISE NOTICE 'No order linked to %; instance reset to IN_STOCK only', v_serial;
    END IF;

    -- Post-claim device data for this unit.
    DELETE FROM firmware_ota_session WHERE led_instance_id = v_instance_id;
    DELETE FROM warranty_ticket      WHERE device_serial_number = v_serial;
END $$;

-- Check the result.
SELECT li.instance_id, li.serial_number, li.status, li.owner_customer_id, lm.stock_quantity
FROM led_instance li
JOIN led_model lm ON lm.model_id = li.model_id
WHERE li.serial_number = 'LMT-64X32-SEED-0003';  -- <== same serial
