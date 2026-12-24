package com.lumintra.backend.store.application;

import com.lumintra.backend.character.domain.model.CharacterVersionSnapshot;
import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.shared.response.PaginationMeta;
import com.lumintra.backend.store.api.response.ManagedStoreProductResponse;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductSpecifications;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Lists store products across all lifecycle statuses for Manager/Admin management views. */
@Service
@RequiredArgsConstructor
public class ListManagedStoreProductsUseCase {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final CharacterLookupService characterLookupService;
    private final EmployeeLookupService employeeLookupService;

    @Transactional(readOnly = true)
    public ManagedStoreProductResponse execute(
            ProductType productType,
            ProductStatus status,
            int page,
            int size
    ) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "productId"));
        Page<ProductEntity> resultPage = productRepository.findAll(
                ProductSpecifications.withManagementFilter(productType, status),
                pageable
        );

        List<ProductEntity> content = resultPage.getContent();
        Map<Long, ManagedStoreProductResponse.CharacterReviewInfo> characterInfoByProductId =
                loadCharacterReviewInfo(content, characterLookupService, employeeLookupService);

        List<ManagedStoreProductResponse.Item> items = content.stream()
                .map(entity -> toItem(entity, productMapper, characterInfoByProductId.get(entity.getProductId())))
                .toList();

        return ManagedStoreProductResponse.builder()
                .items(items)
                .meta(PaginationMeta.from(resultPage))
                .build();
    }

    static Map<Long, ManagedStoreProductResponse.CharacterReviewInfo> loadCharacterReviewInfo(
            List<ProductEntity> products,
            CharacterLookupService characterLookupService,
            EmployeeLookupService employeeLookupService) {
        if (products == null || products.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Long> characterProductIds = products.stream()
                .filter(p -> p.getProductType() == ProductType.CHARACTER && p.getProductId() != null)
                .map(ProductEntity::getProductId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (characterProductIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Long, CharacterVersionSnapshot> detailsByProductId =
                characterLookupService.findDetailsByProductIds(characterProductIds);
        if (detailsByProductId.isEmpty()) {
            return Collections.emptyMap();
        }

        Set<Long> creatorIds = detailsByProductId.values().stream()
                .map(CharacterVersionSnapshot::creatorEmployeeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<Long, EmployeeProfileSnapshot> creatorsById = creatorIds.isEmpty()
                ? Collections.emptyMap()
                : employeeLookupService.findProfilesByEmployeeIds(creatorIds);

        return detailsByProductId.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> {
                            CharacterVersionSnapshot snap = entry.getValue();
                            EmployeeProfileSnapshot creator = snap.creatorEmployeeId() != null
                                    ? creatorsById.get(snap.creatorEmployeeId())
                                    : null;
                            return ManagedStoreProductResponse.CharacterReviewInfo.builder()
                                    .characterId(snap.characterId())
                                    .characterName(snap.characterName())
                                    .previewGifUrl(snap.previewGifUrl())
                                    .frameCount(snap.frameCount())
                                    .frameDelayMs(snap.frameDelayMs())
                                    .creatorName(creator != null ? creator.fullName() : null)
                                    .creatorEmail(creator != null ? creator.email() : null)
                                    .build();
                        }
                ));
    }

    /** Shared with {@link GetManagedStoreProductDetailUseCase} so list and detail stay identical. */
    static ManagedStoreProductResponse.Item toItem(
            ProductEntity entity,
            ProductMapper productMapper,
            ManagedStoreProductResponse.CharacterReviewInfo characterInfo) {
        return ManagedStoreProductResponse.Item.builder()
                .productId(entity.getProductId())
                .productName(entity.getProductName())
                .description(entity.getDescription())
                .productType(entity.getProductType())
                .status(entity.getStatus())
                .rejectionReason(entity.getRejectionReason())
                .basePrice(entity.getBasePrice())
                .thumbnailUrl(entity.getThumbnailUrl())
                .galleryUrls(entity.getGalleryUrls() != null
                        ? List.copyOf(entity.getGalleryUrls())
                        : Collections.emptyList())
                .reviewVideoUrl(entity.getReviewVideoUrl())
                .tags(productMapper.toTagItemList(entity.getTags()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .characterInfo(characterInfo)
                .build();
    }
}
