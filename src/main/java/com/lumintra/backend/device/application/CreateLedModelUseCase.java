package com.lumintra.backend.device.application;

import com.lumintra.backend.device.api.request.CreateLedModelRequest;
import com.lumintra.backend.device.api.response.LedModelListResponse;
import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.mapper.LedModelMapper;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.shared.exception.device.DuplicateLedModelNameException;
import com.lumintra.backend.shared.exception.device.FirmwareAlreadyDeprecatedException;
import com.lumintra.backend.shared.exception.device.FirmwareNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CreateLedModelUseCase {

    private static final Logger log = LoggerFactory.getLogger(CreateLedModelUseCase.class);

    private final LedModelRepository ledModelRepository;
    private final LedModelMapper ledModelMapper;
    private final FirmwareVersionRepository firmwareVersionRepository;

    @Autowired
    public CreateLedModelUseCase(
            LedModelRepository ledModelRepository,
            LedModelMapper ledModelMapper,
            FirmwareVersionRepository firmwareVersionRepository) {
        this.ledModelRepository = ledModelRepository;
        this.ledModelMapper = ledModelMapper;
        this.firmwareVersionRepository = firmwareVersionRepository;
    }

    public CreateLedModelUseCase(
            LedModelRepository ledModelRepository,
            LedModelMapper ledModelMapper) {
        this(ledModelRepository, ledModelMapper, null);
    }

    @Transactional
    public LedModelListResponse.LedModelItem execute(CreateLedModelRequest request) {
        String trimmedName = request.modelName().strip();
        if (ledModelRepository.existsByModelNameIgnoreCase(trimmedName)) {
            log.warn("Failed to create LED model: modelName already exists [modelName={}]", trimmedName);
            throw new DuplicateLedModelNameException(trimmedName);
        }

        FirmwareVersionEntity sourceFirmware = null;
        if (request.initialFirmwareId() != null) {
            if (firmwareVersionRepository == null) {
                throw new FirmwareNotFoundException(request.initialFirmwareId());
            }
            sourceFirmware = firmwareVersionRepository.findById(request.initialFirmwareId())
                    .orElseThrow(() -> new FirmwareNotFoundException(request.initialFirmwareId()));
            if (sourceFirmware.getStatus() == FirmwareStatus.DEPRECATED) {
                throw new FirmwareAlreadyDeprecatedException(request.initialFirmwareId());
            }
        }

        Map<String, Object> specMap = new LinkedHashMap<>();
        specMap.put("widthPx", request.spec().widthPx());
        specMap.put("heightPx", request.spec().heightPx());

        List<Map<String, String>> attributesList = request.spec().attributes().stream()
                .map(attr -> {
                    Map<String, String> entry = new LinkedHashMap<>();
                    entry.put("label", attr.label());
                    entry.put("value", attr.value());
                    return entry;
                })
                .toList();
        specMap.put("attributes", attributesList);

        LedModelEntity entity = LedModelEntity.createStandalone(
                trimmedName,
                request.spec().widthPx(),
                request.spec().heightPx(),
                specMap,
                request.stockQuantity()
        );

        LedModelEntity saved = ledModelRepository.save(entity);

        LedModelListResponse.ActiveFirmwareSummary activeFirmwareSummary = null;
        if (sourceFirmware != null) {
            Instant now = Instant.now();
            FirmwareVersionEntity assignedFirmware = firmwareVersionRepository.save(
                    FirmwareVersionEntity.create(
                            saved.getModelId(),
                            sourceFirmware.getVersion(),
                            sourceFirmware.getChangelog(),
                            sourceFirmware.getStorageObjectKey(),
                            sourceFirmware.getFileSizeBytes() != null ? sourceFirmware.getFileSizeBytes() : 0L,
                            sourceFirmware.getSha256(),
                            FirmwareStatus.ACTIVE,
                            sourceFirmware.getUploadedByEmployeeId(),
                            now
                    )
            );
            activeFirmwareSummary = LedModelListResponse.ActiveFirmwareSummary.builder()
                    .firmwareId(assignedFirmware.getFirmwareId())
                    .version(assignedFirmware.getVersion())
                    .uploadedAt(assignedFirmware.getUploadedAt())
                    .installedDeviceCount(0L)
                    .build();
        }

        log.info("LED model created successfully [modelId={}] [modelName={}] [status={}] [stock={}] [initialFirmwareVersion={}]",
                saved.getModelId(),
                saved.getModelName(),
                saved.getStatus(),
                saved.getStockQuantity(),
                activeFirmwareSummary != null ? activeFirmwareSummary.version() : null);

        return ledModelMapper.toItem(saved, activeFirmwareSummary);
    }
}
