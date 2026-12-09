package com.lumintra.backend.device.infrastructure.persistence;

import com.lumintra.backend.commerce.domain.model.FulfillmentDeviceSnapshot;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.device.domain.model.LedInstanceStatus;
import com.lumintra.backend.device.domain.model.VerifiedDeviceQrPayload;
import com.lumintra.backend.device.domain.service.FactoryQrPayloadService;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedInstanceRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.shared.exception.commerce.OrderFulfillmentException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LedInstanceFulfillmentPortImpl implements LedInstanceFulfillmentPort {

        private static final Logger log = LoggerFactory.getLogger(LedInstanceFulfillmentPortImpl.class);

        private final LedInstanceRepository ledInstanceRepository;
        private final LedModelRepository ledModelRepository;
        private final FactoryQrPayloadService factoryQrPayloadService;

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findModelIdByProductId(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }
        return ledModelRepository.findByProductId(productId).map(LedModelEntity::getModelId);
    }

    @Override
    @Transactional
    public FulfillmentDeviceSnapshot linkAndMarkInTransit(
            String serialNumber,
            Long expectedModelId) {
        if (serialNumber == null || serialNumber.isBlank()) {
            throw new OrderFulfillmentException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "serialNumber must be provided."
            );
        }

        String trimmed = serialNumber.strip();
        LedInstanceEntity instance = ledInstanceRepository.findBySerialNumber(trimmed)
                .orElseThrow(() -> new OrderFulfillmentException(
                        HttpStatus.NOT_FOUND,
                        "DEVICE_NOT_FOUND",
                        "LED instance not found for serial number: " + trimmed + "."
                ));

        return reserveAndMarkInTransit(instance, expectedModelId);
    }

    @Override
    @Transactional
    public FulfillmentDeviceSnapshot linkByQrPayloadAndMarkInTransit(
            String qrPayload,
            Long expectedModelId) {
        if (qrPayload == null || qrPayload.isBlank()) {
            throw new OrderFulfillmentException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "qrPayload must be provided."
            );
        }

        VerifiedDeviceQrPayload verified = factoryQrPayloadService.parseAndVerifyQrPayload(qrPayload);
        LedInstanceEntity instance = ledInstanceRepository
                .findBySerialNumberAndMacAddress(verified.serialNumber(), verified.macAddress())
                .orElseThrow(() -> new OrderFulfillmentException(
                        HttpStatus.NOT_FOUND,
                        "DEVICE_NOT_FOUND",
                        "LED instance not found for verified QR serial/MAC: "
                                + verified.serialNumber() + " (" + verified.macAddress() + ")."
                ));

        return reserveAndMarkInTransit(instance, expectedModelId);
    }

    private FulfillmentDeviceSnapshot reserveAndMarkInTransit(
            LedInstanceEntity instance,
            Long expectedModelId) {
        if (instance.getStatus() != LedInstanceStatus.IN_STOCK) {
            log.warn("LED instance link rejected: not in IN_STOCK [instanceId={}] [status={}]",
                    instance.getInstanceId(), instance.getStatus());
            throw new OrderFulfillmentException(
                    HttpStatus.CONFLICT,
                    "DEVICE_NOT_IN_STOCK",
                    "LED instance is not in IN_STOCK status (current: " + instance.getStatus() + ")."
            );
        }

        if (expectedModelId != null && !Objects.equals(instance.getModelId(), expectedModelId)) {
            log.warn("LED instance link rejected: model mismatch [instanceId={}] [actualModelId={}] [expectedModelId={}]",
                    instance.getInstanceId(), instance.getModelId(), expectedModelId);
            throw new OrderFulfillmentException(
                    HttpStatus.CONFLICT,
                    "HARDWARE_MODEL_MISMATCH",
                    "LED instance model " + instance.getModelId() + " does not match expected model " + expectedModelId + "."
            );
        }

        Instant now = Instant.now();
        int updatedRows = ledInstanceRepository.updateStatusIfCurrent(
                instance.getInstanceId(),
                LedInstanceStatus.IN_STOCK,
                LedInstanceStatus.IN_TRANSIT,
                now
        );

        if (updatedRows == 0) {
            log.warn("LED instance concurrent state conflict [instanceId={}]", instance.getInstanceId());
            throw new OrderFulfillmentException(
                    HttpStatus.CONFLICT,
                    "DEVICE_NOT_IN_STOCK",
                    "LED instance is no longer in IN_STOCK status."
            );
        }

        String modelName = instance.getModelId() != null
                ? ledModelRepository.findById(instance.getModelId()).map(LedModelEntity::getModelName).orElse(null)
                : null;
        if (modelName == null) {
            modelName = "LED Model #" + instance.getModelId();
        }

        log.info("LED instance successfully reserved and transitioned to IN_TRANSIT [instanceId={}] [serialNumber={}] [modelId={}]",
                instance.getInstanceId(), instance.getSerialNumber(), instance.getModelId());

        return new FulfillmentDeviceSnapshot(
                instance.getInstanceId(),
                instance.getModelId(),
                modelName,
                instance.getSerialNumber(),
                instance.getMacAddress(),
                LedInstanceStatus.IN_TRANSIT.name()
        );
    }

    @Override
    @Transactional
    public void releaseToStock(Long instanceId) {
        if (instanceId == null) {
            return;
        }
        int rows = ledInstanceRepository.updateStatusByIdsIfIn(
                List.of(instanceId),
                Set.of(LedInstanceStatus.IN_TRANSIT, LedInstanceStatus.RETURNED),
                LedInstanceStatus.IN_STOCK,
                Instant.now());
        if (rows == 0) {
            rows = ledInstanceRepository.updateStatusIfCurrent(
                    instanceId,
                    LedInstanceStatus.IN_TRANSIT,
                    LedInstanceStatus.IN_STOCK,
                    Instant.now());
        }
        log.info("Released LED instance back to IN_STOCK [instanceId={}] [updatedRows={}]", instanceId, rows);
    }

    @Override
    @Transactional
    public int markReturned(Collection<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return 0;
        }
        int rows = ledInstanceRepository.updateStatusByIdsIfIn(
                instanceIds,
                Set.of(LedInstanceStatus.IN_TRANSIT),
                LedInstanceStatus.RETURNED,
                Instant.now());
        log.info("Marked LED instances as RETURNED [count={}] [updatedRows={}]", instanceIds.size(), rows);
        return rows;
    }

    @Override
    @Transactional
    public int markDecommissioned(Collection<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return 0;
        }
        int rows = ledInstanceRepository.updateStatusByIdsIfIn(
                instanceIds,
                Set.of(LedInstanceStatus.IN_TRANSIT, LedInstanceStatus.RETURNED),
                LedInstanceStatus.DECOMMISSIONED,
                Instant.now());
        log.info("Marked LED instances as DECOMMISSIONED [count={}] [updatedRows={}]", instanceIds.size(), rows);
        return rows;
    }

    @Override
    @Transactional
    public int markInTransitForRedelivery(Collection<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return 0;
        }
        int rows = ledInstanceRepository.updateStatusByIdsIfIn(
                instanceIds,
                Set.of(LedInstanceStatus.RETURNED),
                LedInstanceStatus.IN_TRANSIT,
                Instant.now());
        log.info("Marked returned LED instances back to IN_TRANSIT for redelivery [count={}] [updatedRows={}]",
                instanceIds.size(), rows);
        return rows;
    }

    @Override
    @Transactional(readOnly = true)
    public List<FulfillmentDeviceSnapshot> findInStockDevices(Long modelId, int limit) {
        if (modelId == null || limit <= 0) {
            return List.of();
        }
        return toSnapshots(ledInstanceRepository.findByModelIdAndStatusOrderByInstanceIdAsc(
                modelId, LedInstanceStatus.IN_STOCK, Limit.of(limit)));
    }

    @Override
    @Transactional(readOnly = true)
    public long countInStockDevices(Long modelId) {
        return modelId == null ? 0L : ledInstanceRepository.countByModelIdAndStatus(modelId, LedInstanceStatus.IN_STOCK);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FulfillmentDeviceSnapshot> findDevicesByInstanceIds(Collection<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return List.of();
        }
        return toSnapshots(ledInstanceRepository.findAllById(instanceIds));
    }

    private List<FulfillmentDeviceSnapshot> toSnapshots(List<LedInstanceEntity> instances) {
        Set<Long> modelIds = instances.stream()
                .map(LedInstanceEntity::getModelId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> modelNames = modelIds.isEmpty()
                ? Map.of()
                : ledModelRepository.findAllById(modelIds).stream()
                        .filter(model -> model.getModelName() != null)
                        .collect(Collectors.toMap(LedModelEntity::getModelId, LedModelEntity::getModelName, (a, b) -> a));
        return instances.stream()
                .map(instance -> new FulfillmentDeviceSnapshot(
                        instance.getInstanceId(),
                        instance.getModelId(),
                        modelNames.getOrDefault(instance.getModelId(), "LED Model #" + instance.getModelId()),
                        instance.getSerialNumber(),
                        instance.getMacAddress(),
                        instance.getStatus() != null ? instance.getStatus().name() : null))
                .toList();
    }
}
