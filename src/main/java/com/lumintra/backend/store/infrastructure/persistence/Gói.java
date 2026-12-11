package com.lumintra.backend.store.infrastructure.persistence;

import com.lumintra.backend.character.domain.model.CharacterVersionSnapshot;
import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.device.domain.model.LedModelSnapshot;
import com.lumintra.backend.device.domain.service.LedModelLookupService;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleItemEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleItemRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class Gói
hội viênLookupServiceImpl implements BundleLookupService
{

        private final Gói hội
        viênRepository Gói
        hội viênRepository;
        private final Gói hội
        viênItemRepository Gói
        hội viênItemRepository;
        private final LedModelLookupService ledModelLookupService;
        private final CharacterLookupService characterLookupService;
        private final ProductRepository productRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<BundleSnapshot>

        findByProductId(Long productId) {
        if (productId == null) {
            return Optional.empty();
        }

        return BundleRepository.findByProductId(productId)
                .map(Bundle -> {
                    List<BundleItemEntity> entities = BundleItemRepository
                            .findAllByBundle_Gói

        hội viênId(Bundle.getBundleId());

                    Set<Long> modelIds = entities.stream()
                            .filter(item -> item.getItemType() == BundleItemType.LED && item.getModelId() != null).map(BundleItemEntity::getModelId)
                            .collect(Collectors.toCollection(LinkedHashSet::new));

                    Set<Long> versionIds = entities.stream()
                            .filter(item -> item.getItemType() == BundleItemType.CHARACTER && item.getVersionId() != null).map(BundleItemEntity::getVersionId)
                            .collect(Collectors.toCollection(LinkedHashSet::new));

                    Map<Long, LedModelSnapshot> ledModels = modelIds.isEmpty()
                            ? Collections.emptyMap()
                            : ledModelLookupService.findByModelIds(modelIds);

                    Map<Long, CharacterVersionSnapshot> charVersions = versionIds.isEmpty()
                            ? Collections.emptyMap()
                            : characterLookupService.findDetailsByVersionIds(versionIds);

                    Set<Long> componentProductIds = new LinkedHashSet<>();
                    ledModels.values().stream()
                            .map(LedModelSnapshot::productId)
                            .filter(Objects::nonNull)
                            .forEach(componentProductIds::add);
                    charVersions.values().stream()
                            .map(CharacterVersionSnapshot::productId)
                            .filter(Objects::nonNull)
                            .forEach(componentProductIds::add);

                    Map<Long, BigDecimal> componentPrices = componentProductIds.isEmpty()
                            ? Collections.emptyMap()
                            : productRepository.findAllById(componentProductIds).stream()
                                    .collect(Collectors.toMap(
                                            ProductEntity::getProductId,
                                            ProductEntity::getBasePrice,
                                            (a, b) -> a));

                    List<BundleSnapshot.BundleItemSnapshot> itemSnapshots = entities.stream()
                            .map(entity -> toItemSnapshot(entity, ledModels, charVersions, componentPrices))
                            .toList();

                    return new Gói hội

        viênSnapshot(
                            Bundle.getBundleId(),
                            Bundle.getProductId(),
                            Bundle.getBundleName(),
                            Bundle.getOriginalPrice(),
                            Bundle.getBundlePrice(),
                            Bundle.getStatus(),
                            Bundle.getStartAt(),
                            Bundle.getEndAt(),
                            itemSnapshots
                    );
                });}

    private Gói hội
        viênSnapshot.Gói hội

        viênItemSnapshot toItemSnapshot(
            BundleItemEntity entity,
            Map<Long, LedModelSnapshot> ledModels,
            Map<Long, CharacterVersionSnapshot> charVersions,
            Map<Long, BigDecimal> componentPrices) {
        Long componentProductId = null;
        if (entity.getItemType() == BundleItemType.LED && entity.getModelId() != null) {
            LedModelSnapshot led = ledModels.get(entity.getModelId());
            if (led != null) {
                componentProductId = led.productId();
            }
        } else if (entity.getItemType() == BundleItemType.CHARACTER && entity.getVersionId() != null) {
            CharacterVersionSnapshot version = charVersions.get(entity.getVersionId());
            if (version != null) {
                componentProductId = version.productId();
            }
        }
        BigDecimal unitPrice = componentProductId != null ? componentPrices.get(componentProductId) : null;
        return new BundleSnapshot.Gói hội

        viênItemSnapshot(
                entity.getBundleItemId(),
                entity.getItemType(),
                entity.getModelId(),
                entity.getVersionId(),
                entity.getQuantity(),
                unitPrice
        );
    }
}
