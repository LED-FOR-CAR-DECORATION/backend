-- DEV/TEST ONLY. Never run against prod.
--
-- Wipes uploaded firmware so the upload / OTA flow can be replayed from scratch:
--   firmware_ota_session -> deleted
--   led_instance.current_firmware_id / firmware_updated_at -> cleared
--   firmware_version -> deleted, id sequence restarted at 1
--
-- Scope: leave v_model_id NULL to wipe every model, or set it to wipe one model only
-- (the id sequence is only restarted on a full wipe).
-- Binaries in object storage (storage_object_key) are NOT removed; re-uploading the same
-- version just writes a new key.
--
-- No TRUNCATE ... CASCADE on purpose: it would follow the FK into led_instance and wipe devices.

DO $$
DECLARE
    v_model_id BIGINT := NULL;  -- <== NULL = all models, or e.g. 1
    v_sessions INT;
    v_devices  INT;
    v_versions INT;
BEGIN
    DELETE FROM firmware_ota_session s
    USING firmware_version f
    WHERE s.firmware_id = f.firmware_id
      AND (v_model_id IS NULL OR f.model_id = v_model_id);
    GET DIAGNOSTICS v_sessions = ROW_COUNT;

    UPDATE led_instance li
    SET current_firmware_id = NULL,
        firmware_updated_at = NULL,
        updated_at          = now()
    FROM firmware_version f
    WHERE li.current_firmware_id = f.firmware_id
      AND (v_model_id IS NULL OR f.model_id = v_model_id);
    GET DIAGNOSTICS v_devices = ROW_COUNT;

    DELETE FROM firmware_version
    WHERE v_model_id IS NULL OR model_id = v_model_id;
    GET DIAGNOSTICS v_versions = ROW_COUNT;

    IF v_model_id IS NULL THEN
        PERFORM setval(pg_get_serial_sequence('firmware_version', 'firmware_id'), 1, false);
        PERFORM setval(pg_get_serial_sequence('firmware_ota_session', 'session_id'), 1, false);
    END IF;

    RAISE NOTICE 'Deleted % firmware version(s), % OTA session(s); cleared firmware on % device(s)',
        v_versions, v_sessions, v_devices;
END $$;

-- Check the result.
SELECT (SELECT count(*) FROM firmware_version)                                   AS firmware_versions,
       (SELECT count(*) FROM firmware_ota_session)                               AS ota_sessions,
       (SELECT count(*) FROM led_instance WHERE current_firmware_id IS NOT NULL) AS devices_with_firmware;
