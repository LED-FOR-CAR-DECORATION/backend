package com.lumintra.backend.device.application;

import com.lumintra.backend.device.api.response.SelectableFirmwareOptionResponse;
import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lists non-deprecated firmware releases that ADMIN/MANAGER can assign as the initial
 * ACTIVE firmware when registering a new LED hardware model.
 */
@Service
@RequiredArgsConstructor
public class ListSelectableFirmwareOptionsUseCase {

    private static final Logger log = LoggerFactory.getLogger(ListSelectableFirmwareOptionsUseCase.class);
    private static final List<FirmwareStatus> SELECTABLE_STATUSES =
            List.of(FirmwareStatus.ACTIVE, FirmwareStatus.SUPERSEDED);

    private static final Comparator<FirmwareVersionEntity> OPTION_ORDER = Comparator
            .comparing((FirmwareVersionEntity f) -> f.getStatus() == FirmwareStatus.ACTIVE ? 0 : 1)
            .thenComparing(FirmwareVersionEntity::getUploadedAt,
                    Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(FirmwareVersionEntity::getFirmwareId,
                    Comparator.nullsLast(Comparator.reverseOrder()));

    private final FirmwareVersionRepository firmwareVersionRepository;
    private final LedModelRepository ledModelRepository;

    @Transactional(readOnly = true)
    public List<SelectableFirmwareOptionResponse> execute() {
        List<FirmwareVersionEntity> releases = firmwareVersionRepository
                .findByStatusInOrderByUploadedAtDescFirmwareIdDesc(SELECTABLE_STATUSES);
        if (releases.isEmpty()) {
            return List.of();
        }

        Set<Long> modelIds = releases.stream()
                .map(FirmwareVersionEntity::getModelId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, LedModelEntity> modelsById = modelIds.isEmpty()
                ? Map.of()
                : ledModelRepository.findAllById(modelIds).stream()
                        .collect(Collectors.toMap(LedModelEntity::getModelId, Function.identity()));

        List<SelectableFirmwareOptionResponse> options = releases.stream()
                .sorted(OPTION_ORDER)
                .map(release -> toOption(release, modelsById.get(release.getModelId())))
                .toList();

        log.info("Listed selectable firmware options for LED model creation [count={}]", options.size());
        return options;
    }

    private static SelectableFirmwareOptionResponse toOption(
            FirmwareVersionEntity release,
            LedModelEntity sourceModel) {
        Integer widthPx = null;
        Integer heightPx = null;
        if (sourceModel != null) {
            int[] extracted = LedModelEntity.extractDimensions(sourceModel.getSpec());
            widthPx = sourceModel.getWidthPx() != null
                    ? sourceModel.getWidthPx()
                    : (extracted[0] > 0 ? extracted[0] : null);
            heightPx = sourceModel.getHeightPx() != null
                    ? sourceModel.getHeightPx()
                    : (extracted[1] > 0 ? extracted[1] : null);
        }

        return SelectableFirmwareOptionResponse.builder()
                .firmwareId(release.getFirmwareId())
                .version(release.getVersion())
                .status(release.getStatus())
                .sourceModelId(release.getModelId())
                .sourceModelName(sourceModel != null ? sourceModel.getModelName() : null)
                .widthPx(widthPx)
                .heightPx(heightPx)
                .changelog(release.getChangelog())
                .fileSizeBytes(release.getFileSizeBytes())
                .uploadedAt(release.getUploadedAt())
                .build();
    }
}

