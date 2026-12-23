package com.lumintra.backend.device.application;

import com.lumintra.backend.device.api.request.CreateLedModelRequest;
import com.lumintra.backend.device.api.request.InitialFirmwareRequest;
import com.lumintra.backend.device.api.response.LedModelListResponse;
import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.domain.model.FirmwareVersionNumber;
import com.lumintra.backend.device.domain.service.FirmwareBinaryStorage;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.mapper.LedModelMapper;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.device.DuplicateLedModelNameException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DEV-02: creates an LED model together with its first firmware release, so no model exists without firmware.
 * The binary is stored before the database transaction opens and removed again if saving fails.
 */
@Service
@RequiredArgsConstructor
public class CreateLedModelUseCase {

    private static final Logger log = LoggerFactory.getLogger(CreateLedModelUseCase.class);

    private static final Set<String> ALLOWED_ROLES = Set.of("ADMIN", "MANAGER");

    private final LedModelRepository ledModelRepository;
    private final FirmwareVersionRepository firmwareVersionRepository;
    private final FirmwareBinaryStorage binaryStorage;
    private final FirmwareImageReader imageReader;
    private final InternalEmployeeAccessService employeeAccess;
    private final LedModelMapper ledModelMapper;
    private final TransactionTemplate transactionTemplate;

    public LedModelListResponse.LedModelItem execute(
            String subject, CreateLedModelRequest request, InitialFirmwareRequest firmware) {
        Long employeeId = employeeAccess.requireActiveEmployeeId(subject, ALLOWED_ROLES);
        String version = FirmwareVersionNumber.parse(firmware.version()).toString();
        FirmwareImageReader.FirmwareImage image = imageReader.read(firmware.file());

        String trimmedName = request.modelName().strip();
        if (ledModelRepository.existsByModelNameIgnoreCase(trimmedName)) {
            log.warn("Failed to create LED model: modelName already exists [modelName={}]", trimmedName);
            throw new DuplicateLedModelNameException(trimmedName);
        }

        String objectKey = FirmwareBinaryStorage.newModelObjectKey(version);
        binaryStorage.upload(objectKey, image.content());

        LedModelListResponse.LedModelItem created;
        try {
            created = transactionTemplate.execute(status -> {
                LedModelEntity model = ledModelRepository.save(newModel(trimmedName, request));
                FirmwareVersionEntity release = firmwareVersionRepository.saveAndFlush(FirmwareVersionEntity.create(
                        model.getModelId(), version, firmware.changelog().strip(), objectKey,
                        image.content().length, image.sha256(), FirmwareStatus.ACTIVE, employeeId, Instant.now()));
                return ledModelMapper.toItem(model, LedModelListResponse.ActiveFirmwareSummary.builder()
                        .firmwareId(release.getFirmwareId())
                        .version(release.getVersion())
                        .uploadedAt(release.getUploadedAt())
                        .installedDeviceCount(0L)
                        .build());
            });
        } catch (RuntimeException ex) {
            binaryStorage.delete(objectKey);
            throw ex;
        }

        log.info("LED model created with firmware [modelId={}] [status={}] [stock={}] [firmwareVersion={}] [employeeId={}]",
                created.modelId(), created.status(), created.stockQuantity(), version, employeeId);
        return created;
    }

    private static LedModelEntity newModel(String modelName, CreateLedModelRequest request) {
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

        return LedModelEntity.createStandalone(
                modelName,
                request.spec().widthPx(),
                request.spec().heightPx(),
                specMap,
                request.stockQuantity()
        );
    }
}
