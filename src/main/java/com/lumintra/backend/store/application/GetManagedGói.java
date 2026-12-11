package com.lumintra.backend.store.application;

import com.lumintra.backend.character.domain.model.CharacterVersionSnapshot;
import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.device.domain.model.LedModelSnapshot;
import com.lumintra.backend.device.domain.service.LedModelLookupService;
import com.lumintra.backend.shared.exception.store.BundleNotFoundException;
import com.lumintra.backend.store.api.response.ManagedBundleDetailResponse;
import com.lumintra.backend.store.api.response.ProductDetailResponse;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleItemEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleItemRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GetManagedGói
hội viênDetailUseCase
{

        private final Gói hội
        viênRepository Gói
        hội viênRepository;
        private final Gói hội
        viênItemRepository Gói
        hội viênItemRepository;
        private final ProductRepository productRepository;
        private final LedModelLookupService ledModelLookupService;
        private final CharacterLookupService characterLookupService;
        private final ProductMapper productMapper;

    @Transactional(readOnly = true)
    public ManagedGói hội

        viênDetailResponse execute(Long id) {
                if (id == null || id <= 0) {
                        throw new BundleNotFoundException();
                }

                BundleEntity Bundle = BundleRepository.findById(id)
                                .or(() -> BundleRepository.findByProductId(id))
                                .orElseThrow(BundleNotFoundException::new);

                ProductEntity BundleProduct = productRepository.findById(Bundle.getProductId()).orElse(null);
                List<BundleItemEntity> BundleItems = BundleItemRepository
                                .findAllByBundle_BundleIdOrderByBundleItemIdAsc(Bundle.getBundleId());

                Set<Long> modelIds = BundleItems.stream()
                                .filter(item -> item.getItemType() == BundleItemType.LED && item.getModelId() != null)
                                .map(BundleItemEntity::getModelId)
                                .collect(Collectors.toCollection(LinkedHashSet::new));

                Set<Long> versionIds = BundleItems.stream()
                                .filter(item -> item.getItemType() == BundleItemType.CHARACTER
                                                && item.getVersionId() != null)
                                .map(BundleItemEntity::getVersionId)
                                .collect(Collectors.toCollection(LinkedHashSet::new));

                Map<Long, LedModelSnapshot> ledModels = modelIds.isEmpty()
                                ? Collections.emptyMap()
                                : ledModelLookupService.findByModelIds(modelIds);

                Map<Long, CharacterVersionSnapshot> characterVersions = versionIds.isEmpty()
                                ? Collections.emptyMap()
                                : characterLookupService.findDetailsByVersionIds(versionIds);

                Set<Long> componentProductIds = new LinkedHashSet<>();
                ledModels.values().stream()
                                .map(LedModelSnapshot::productId)
                                .filter(Objects::nonNull)
                                .forEach(componentProductIds::add);
                characterVersions.values().stream()
                                .map(CharacterVersionSnapshot::productId)
                                .filter(Objects::nonNull)
                                .forEach(componentProductIds::add);

                Map<Long, ProductEntity> componentProducts = componentProductIds.isEmpty()
                                ? Collections.emptyMap()
                                : productRepository.findAllById(componentProductIds).stream()
                                                .collect(Collectors.toMap(
                                                                ProductEntity::getProductId,
                                                                Function.identity(),
                                                                (existing, replacement) -> existing));

                List<ProductDetailResponse.BundleItemDetail> resolvedItems = BundleItems.stream()
                                .map(item -> productMapper.toBundleItemDetail(item, ledModels, characterVersions,
                                                componentProducts))
                                .toList();

                List<String> galleryUrls = BundleProduct != null && BundleProduct.getGalleryUrls() != null
                                ? List.copyOf(BundleProduct.getGalleryUrls())
                                : Collections.emptyList();

                List<Long> tagIds = BundleProduct != null && BundleProduct.getTags() != null
                                ? BundleProduct.getTags().stream()
                                                .map(TagEntity::getTagId)
                                                .filter(Objects::nonNull)
                                                .sorted()
                                                .toList()
                                : Collections.emptyList();

                return ManagedBundleDetailResponse.builder()
                                .BundleId(Bundle.getBundleId())
                                .productId(Bundle.getProductId())
                                .BundleName(Bundle.getBundleName())
                                .description(Bundle.getDescription())
                                .thumbnailUrl(BundleProduct != null ? BundleProduct.getThumbnailUrl() : null)
                                .galleryUrls(galleryUrls)
                                .originalPrice(Bundle.getOriginalPrice())
                                .BundlePrice(Bundle.getBundlePrice())
                                .status(Bundle.getStatus())
                                .tagIds(tagIds)
                                .items(resolvedItems)
                                .build();
        }
}
