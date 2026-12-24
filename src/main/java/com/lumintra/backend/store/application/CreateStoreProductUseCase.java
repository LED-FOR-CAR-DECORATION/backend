package com.lumintra.backend.store.application;

import com.lumintra.backend.character.domain.service.CharacterProductLinkService;
import com.lumintra.backend.device.domain.service.LedModelCreationService;
import com.lumintra.backend.shared.exception.store.StoreProductReferenceException;
import com.lumintra.backend.shared.exception.store.StoreProductReferenceException.Reason;
import com.lumintra.backend.store.api.request.CreateStoreProductRequest;
import com.lumintra.backend.store.api.response.CreatedStoreProductResponse;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.model.YoutubeVideoLink;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.TagRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class CreateStoreProductUseCase {
    private final ProductRepository products;
    private final TagRepository tags;
    private final CharacterProductLinkService characters;
    private final LedModelCreationService ledModels;

    @Transactional
    public CreatedStoreProductResponse execute(CreateStoreProductRequest request) {
        return create(request, null);
    }

    @Transactional
    public CreatedStoreProductResponse submitDesignerDraft(CreateStoreProductRequest request, long designerEmployeeId) {
        var draft = new CreateStoreProductRequest(request.productName(), ProductType.CHARACTER, BigDecimal.ZERO,
                request.description(), request.thumbnailUrl(), request.galleryUrls(), request.tagIds(),
                request.characterVersionId(), null);
        return create(draft, designerEmployeeId);
    }

    private CreatedStoreProductResponse create(CreateStoreProductRequest request, Long designerEmployeeId) {
        var ids =
                request.tagIds() == null
                        ? List.<Long>of()
                        : request.tagIds().stream().distinct().toList();
        var selectedTags = ids.isEmpty() ? List.<TagEntity>of() : tags.findAllById(ids);
        if (selectedTags.size() != ids.size()) {
            throw new StoreProductReferenceException(
                    Reason.TAG_NOT_FOUND, "One or more tags were not found.");
        }
        var draft =
                        ProductEntity.create(
                                request.productName(),
                                request.productType(),
                                request.basePrice(),
                                request.description(),
                                request.thumbnailUrl(),
                                request.galleryUrls(),
                                ProductStatus.UNPUBLISHED,
                                new HashSet<>(selectedTags));
        draft.setReviewVideoUrl(YoutubeVideoLink.normalize(request.reviewVideoUrl()));
        var product = products.save(draft);

        CreatedStoreProductResponse.LedDetails createdLed = null;
        if (product.getProductType() == ProductType.CHARACTER) {
            if (designerEmployeeId == null) {
                characters.linkVersion(request.characterVersionId(), product.getProductId());
            } else {
                characters.linkOwnedVersion(request.characterVersionId(), product.getProductId(), designerEmployeeId);
            }
        } else if (request.ledModelId() != null) {
            var linked = ledModels.linkExistingToProduct(request.ledModelId(), product.getProductId());
            var spec = linked.spec() == null ? Map.<String, Object>of() : linked.spec();
            createdLed =
                    new CreatedStoreProductResponse.LedDetails(
                            linked.modelId(),
                            linked.modelName(),
                            spec,
                            linked.stockQuantity());
        }

        return new CreatedStoreProductResponse(
                product.getProductId(),
                product.getProductName(),
                product.getProductType(),
                product.getBasePrice(),
                product.getDescription(),
                product.getThumbnailUrl(),
                List.copyOf(product.getGalleryUrls()),
                product.getStatus(),
                ids,
                request.characterVersionId(),
                createdLed,
                product.getReviewVideoUrl());
    }
}
