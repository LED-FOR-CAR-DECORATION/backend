package com.lumintra.backend.device;

import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.domain.model.LedInstanceStatus;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedInstanceRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;

import java.time.Instant;
import java.util.Map;

/** Parent rows the device persistence tests need now that their ids are real foreign keys. */
final class DeviceFixtures {

    private DeviceFixtures() {}

    static Long model(LedModelRepository repository, String name) {
        return repository.saveAndFlush(LedModelEntity.createStandalone(
                name, 64, 64, Map.of("widthPx", 64, "heightPx", 64), 5L)).getModelId();
    }

    static Long firmware(FirmwareVersionRepository repository, Long modelId, String version) {
        return repository.saveAndFlush(FirmwareVersionEntity.create(modelId, version, "notes",
                "firmware/" + modelId + "/" + version + ".bin", 2048L, "c".repeat(64),
                FirmwareStatus.ACTIVE, 1L, Instant.now())).getFirmwareId();
    }

    static Long device(LedInstanceRepository repository, Long modelId, String serial, String mac) {
        return repository.saveAndFlush(LedInstanceEntity.createWithState(
                modelId, serial, mac, 55L, "Car", LedInstanceStatus.BOUND,
                Instant.now(), Instant.now(), Instant.now())).getInstanceId();
    }
}
