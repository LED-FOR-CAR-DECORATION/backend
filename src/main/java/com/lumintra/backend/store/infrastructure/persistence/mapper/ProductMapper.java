package com.lumintra.backend.store.infrastructure.persistence.mapper;

import com.lumintra.backend.store.domain.model.MemberTier;

import com.lumintra.backend.character.domain.model.CharacterVersionSnapshot;
import com.lumintra.backend.device.domain.model.LedModelSnapshot;
import com.lumintra.backend.shared.response.PaginationMeta;
import com.lumintra.backend.store.api.response.ProductDetailResponse;
import com.lumintra.backend.store.api.response.ProductListResponse;
import com.lumintra.backend.store.api.response.RecommendedProductResponse;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleItemEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class ProductMapper {

    public ProductListResponse toProductListResponse(Page<ProductEntity> page) {
        return toProductListResponse(page, Collections.emptyMap(), Collections.emptyMap());
    }

    /** {@code subscriptionDetailsByProductId} supplies plan benefits for the SUBSCRIPTION items of the page. */
    public ProductListResponse toProductListResponse(
            Page<ProductEntity> page, Map<Long, SubscriptionDetailEntity> subscriptionDetailsByProductId) {
        return toProductListResponse(page, subscriptionDetailsByProductId, Collections.emptyMap());
    }

    /**
     * Maps a page of products with pre-loaded subscription details and per-product sales counts.
     */
    public ProductListResponse toProductListResponse(
            Page<ProductEntity> page,
            Map<Long, SubscriptionDetailEntity> subscriptionDetailsByProductId,
            Map<Long, Long> soldCountsByProductId) {
        return toProductListResponse(page, subscriptionDetailsByProductId, soldCountsByProductId, Collections.emptyMap());
    }

    /**
     * Maps a page of products with pre-loaded subscription details, sales counts, and hardware stock counts.
     */
    public ProductListResponse toProductListResponse(
            Page<ProductEntity> page,
            Map<Long, SubscriptionDetailEntity> subscriptionDetailsByProductId,
            Map<Long, Long> soldCountsByProductId,
            Map<Long, Long> stockQuantitiesByProductId) {
        if (page == null) {
            return new ProductListResponse(Collections.emptyList(), null);
        }
        Map<Long, SubscriptionDetailEntity> safeSubscriptions =
                subscriptionDetailsByProductId != null ? subscriptionDetailsByProductId : Collections.emptyMap();
        Map<Long, Long> safeSoldCounts =
                soldCountsByProductId != null ? soldCountsByProductId : Collections.emptyMap();
        Map<Long, Long> safeStocks =
                stockQuantitiesByProductId != null ? stockQuantitiesByProductId : Collections.emptyMap();

        List<ProductListResponse.ProductItem> items = page.getContent().stream()
                .map(entity -> toProductItem(
                        entity,
                        safeSoldCounts.getOrDefault(entity.getProductId(), 0L),
                        resolveListStockQuantity(entity, safeStocks),
                        safeSubscriptions.get(entity.getProductId())))
                .toList();
        PaginationMeta meta = PaginationMeta.from(page);
        return new ProductListResponse(items, meta);
    }

    public ProductListResponse.ProductItem toProductItem(ProductEntity entity) {
        return toProductItem(entity, 0L, null, null);
    }

    private ProductListResponse.ProductItem toProductItem(
            ProductEntity entity, long soldCount, Long stockQuantity, SubscriptionDetailEntity subscriptionDetail) {
        if (entity == null) {
            return null;
        }

        return ProductListResponse.ProductItem.builder()
                .productId(entity.getProductId())
                .productName(entity.getProductName())
                .description(entity.getDescription())
                .productType(entity.getProductType())
                .basePrice(entity.getBasePrice())
                .thumbnailUrl(entity.getThumbnailUrl())
                .galleryUrls(entity.getGalleryUrls() != null ? entity.getGalleryUrls() : Collections.emptyList())
                .tags(toTagItemList(entity.getTags()))
                .createdAt(entity.getCreatedAt())
                .soldCount(soldCount)
                .stockQuantity(stockQuantity)
                .subscriptionDetails(entity.getProductType() == ProductType.SUBSCRIPTION
                        ? toSubscriptionDetail(subscriptionDetail)
                        : null)
                .build();
    }

    private Long resolveListStockQuantity(ProductEntity entity, Map<Long, Long> safeStocks) {
        if (entity == null || entity.getProductId() == null) {
            return null;
        }
        if (safeStocks.containsKey(entity.getProductId())) {
            Long raw = safeStocks.get(entity.getProductId());
            return raw != null ? Math.max(0L, raw) : null;
        }
        return null;
    }

    public RecommendedProductResponse toRecommendedProductResponse(
            ProductEntity entity,
            long soldCount,
            Integer rank,
            String reason,
            java.time.Instant latestStockedAt,
            LedModelSnapshot ledModel,
            SubscriptionDetailEntity subscriptionDetail) {
        Long derivedStock = (entity != null && entity.getProductType() == ProductType.LED && ledModel != null && ledModel.stockQuantity() != null)
                ? Math.max(0L, ledModel.stockQuantity())
                : null;
        return toRecommendedProductResponse(entity, soldCount, derivedStock, rank, reason, latestStockedAt, ledModel, subscriptionDetail);
    }

    public RecommendedProductResponse toRecommendedProductResponse(
            ProductEntity entity,
            long soldCount,
            Long stockQuantity,
            Integer rank,
            String reason,
            java.time.Instant latestStockedAt,
            LedModelSnapshot ledModel,
            SubscriptionDetailEntity subscriptionDetail) {
        if (entity == null) {
            return null;
        }
        return RecommendedProductResponse.builder()
                .productId(entity.getProductId())
                .productName(entity.getProductName())
                .description(entity.getDescription())
                .productType(entity.getProductType())
                .basePrice(entity.getBasePrice())
                .thumbnailUrl(entity.getThumbnailUrl())
                .galleryUrls(entity.getGalleryUrls() != null ? List.copyOf(entity.getGalleryUrls()) : Collections.emptyList())
                .tags(toTagItemList(entity.getTags()))
                .createdAt(entity.getCreatedAt())
                .soldCount(soldCount)
                .stockQuantity(stockQuantity)
                .rank(rank)
                .reason(reason)
                .latestStockedAt(latestStockedAt)
                .ledDetails(entity.getProductType() == ProductType.LED ? toLedDetail(ledModel) : null)
                .subscriptionDetails(entity.getProductType() == ProductType.SUBSCRIPTION ? toSubscriptionDetail(subscriptionDetail) : null)
                .build();
    }

    public List<ProductListResponse.ProductItem> toProductItemList(List<ProductEntity> entities) {
        if (entities == null) {
            return Collections.emptyList();
        }
        return entities.stream()
                .map(this::toProductItem)
                .toList();
    }

    public ProductListResponse.ProductItem.TagItem toTagItem(TagEntity entity) {
        if (entity == null) {
            return null;
        }
        return ProductListResponse.ProductItem.TagItem.builder()
                .tagId(entity.getTagId())
                .name(entity.getName())
                .description(entity.getDescription())
                .build();
    }

    public List<ProductListResponse.ProductItem.TagItem> toTagItemList(Set<TagEntity> tags) {
        if (tags == null || tags.isEmpty()) {
            return Collections.emptyList();
        }
        return tags.stream()
                .map(this::toTagItem)
                .toList();
    }

    public ProductDetailResponse toProductDetailResponse(
            ProductEntity entity,
            LedModelSnapshot ledModel,
            CharacterVersionSnapshot characterVersion,
            BundleEntity bundle,
            List<BundleItemEntity> bundleItems,
            Map<Long, LedModelSnapshot> bundleLedModels,
            Map<Long, CharacterVersionSnapshot> bundleCharacterVersions,
            SubscriptionDetailEntity subscriptionDetail) {
        return toProductDetailResponse(
                entity,
                ledModel,
                characterVersion,
                bundle,
                bundleItems,
                bundleLedModels,
                bundleCharacterVersions,
                Collections.emptyMap(),
                subscriptionDetail
        );
    }

    public ProductDetailResponse toProductDetailResponse(
            ProductEntity entity,
            LedModelSnapshot ledModel,
            CharacterVersionSnapshot characterVersion,
            BundleEntity bundle,
            List<BundleItemEntity> bundleItems,
            Map<Long, LedModelSnapshot> bundleLedModels,
            Map<Long, CharacterVersionSnapshot> bundleCharacterVersions,
            Map<Long, ProductEntity> bundleComponentProducts,
            SubscriptionDetailEntity subscriptionDetail) {
        if (entity == null) {
            return null;
        }

        ProductType type = entity.getProductType();

        Long stockQuantity = resolveDetailStockQuantity(type, ledModel, bundleItems, bundleLedModels);

        return ProductDetailResponse.builder()
                .productId(entity.getProductId())
                .productName(entity.getProductName())
                .description(entity.getDescription())
                .productType(type)
                .basePrice(entity.getBasePrice())
                .status(entity.getStatus())
                .thumbnailUrl(entity.getThumbnailUrl())
                .galleryUrls(entity.getGalleryUrls() != null ? List.copyOf(entity.getGalleryUrls()) : Collections.emptyList())
                .reviewVideoUrl(entity.getReviewVideoUrl())
                .tags(toDetailTagItems(entity.getTags()))
                .stockQuantity(stockQuantity)
                .ledDetails(type == ProductType.LED ? toLedDetail(ledModel) : null)
                .characterDetails(type == ProductType.CHARACTER ? toCharacterDetail(characterVersion) : null)
                .bundleDetails(type == ProductType.BUNDLE
                        ? toBundleDetail(bundle, bundleItems, bundleLedModels, bundleCharacterVersions, bundleComponentProducts)
                        : null)
                .subscriptionDetails(type == ProductType.SUBSCRIPTION
                        ? toSubscriptionDetail(subscriptionDetail)
                        : null)
                .createdAt(entity.getCreatedAt())
                .build();
    }

    private Long resolveDetailStockQuantity(
            ProductType type,
            LedModelSnapshot ledModel,
            List<BundleItemEntity> bundleItems,
            Map<Long, LedModelSnapshot> bundleLedModels) {
        if (type == ProductType.LED) {
            return ledModel != null && ledModel.stockQuantity() != null
                    ? Math.max(0L, ledModel.stockQuantity())
                    : 0L;
        }
        if (type == ProductType.BUNDLE && bundleItems != null && !bundleItems.isEmpty()) {
            Map<Long, Long> requiredByModelId = new java.util.HashMap<>();
            for (BundleItemEntity item : bundleItems) {
                if (item.getItemType() == BundleItemType.LED && item.getModelId() != null) {
                    requiredByModelId.merge(item.getModelId(), (long) Math.max(1, item.getQuantity()), Long::sum);
                }
            }
            if (requiredByModelId.isEmpty()) {
                return null;
            }
            Map<Long, LedModelSnapshot> safeLedModels = bundleLedModels != null ? bundleLedModels : Collections.emptyMap();
            long minBundles = Long.MAX_VALUE;
            for (Map.Entry<Long, Long> entry : requiredByModelId.entrySet()) {
                LedModelSnapshot led = safeLedModels.get(entry.getKey());
                long available = (led != null && led.stockQuantity() != null) ? Math.max(0L, led.stockQuantity()) : 0L;
                minBundles = Math.min(minBundles, available / Math.max(1L, entry.getValue()));
            }
            return minBundles == Long.MAX_VALUE ? 0L : minBundles;
        }
        return null;
    }

    private List<ProductDetailResponse.TagItem> toDetailTagItems(Set<TagEntity> tags) {
        if (tags == null || tags.isEmpty()) {
            return Collections.emptyList();
        }
        return tags.stream()
                .sorted(Comparator.comparing(TagEntity::getTagId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(tag -> ProductDetailResponse.TagItem.builder()
                        .tagId(tag.getTagId())
                        .name(tag.getName())
                        .description(tag.getDescription())
                        .build())
                .toList();
    }

    private ProductDetailResponse.LedDetail toLedDetail(LedModelSnapshot ledModel) {
        if (ledModel == null) {
            return null;
        }
        Map<String, Object> specifications = ledModel.spec() != null
                ? new LinkedHashMap<>(ledModel.spec())
                : Collections.emptyMap();
        return ProductDetailResponse.LedDetail.builder()
                .modelId(ledModel.modelId())
                .modelName(ledModel.modelName())
                .specifications(specifications)
                .stockQuantity(ledModel.stockQuantity())
                .build();
    }

    private ProductDetailResponse.CharacterDetail toCharacterDetail(CharacterVersionSnapshot characterVersion) {
        if (characterVersion == null) {
            return null;
        }
        return ProductDetailResponse.CharacterDetail.builder()
                .characterId(characterVersion.characterId())
                .characterName(characterVersion.characterName())
                .description(characterVersion.description())
                .versionNumber(characterVersion.versionNumber())
                .previewGifUrl(characterVersion.previewGifUrl())
                .frameCount(characterVersion.frameCount())
                .frameDelayMs(characterVersion.frameDelayMs())
                .build();
    }

    private ProductDetailResponse.BundleDetail toBundleDetail(
            BundleEntity bundle,
            List<BundleItemEntity> bundleItems,
            Map<Long, LedModelSnapshot> bundleLedModels,
            Map<Long, CharacterVersionSnapshot> bundleCharacterVersions,
            Map<Long, ProductEntity> bundleComponentProducts) {
        if (bundle == null) {
            return null;
        }

        Map<Long, LedModelSnapshot> safeLedModels = bundleLedModels != null ? bundleLedModels : Collections.emptyMap();
        Map<Long, CharacterVersionSnapshot> safeCharacters =
                bundleCharacterVersions != null ? bundleCharacterVersions : Collections.emptyMap();
        Map<Long, ProductEntity> safeProducts =
                bundleComponentProducts != null ? bundleComponentProducts : Collections.emptyMap();

        List<ProductDetailResponse.BundleItemDetail> items = bundleItems == null
                ? Collections.emptyList()
                : bundleItems.stream()
                        .map(item -> toBundleItemDetail(item, safeLedModels, safeCharacters, safeProducts))
                        .toList();

        return ProductDetailResponse.BundleDetail.builder()
                .bundleId(bundle.getBundleId())
                .bundleName(bundle.getBundleName())
                .description(bundle.getDescription())
                .originalPrice(bundle.getOriginalPrice())
                .bundlePrice(bundle.getBundlePrice())
                .startAt(bundle.getStartAt())
                .endAt(bundle.getEndAt())
                .items(items)
                .build();
    }

    public ProductDetailResponse.BundleItemDetail toBundleItemDetail(
            BundleItemEntity item,
            Map<Long, LedModelSnapshot> bundleLedModels,
            Map<Long, CharacterVersionSnapshot> bundleCharacterVersions,
            Map<Long, ProductEntity> bundleComponentProducts) {
        Map<Long, ProductEntity> safeProducts =
                bundleComponentProducts != null ? bundleComponentProducts : Collections.emptyMap();
        if (item.getItemType() == BundleItemType.LED) {
            LedModelSnapshot led = item.getModelId() != null ? bundleLedModels.get(item.getModelId()) : null;
            Long componentProductId = led != null ? led.productId() : null;
            ProductEntity componentProduct = componentProductId != null ? safeProducts.get(componentProductId) : null;
            Map<String, Object> specs = (led != null && led.spec() != null && !led.spec().isEmpty())
                    ? new LinkedHashMap<>(led.spec())
                    : null;
            return ProductDetailResponse.BundleItemDetail.builder()
                    .itemType(BundleItemType.LED)
                    .productId(componentProductId)
                    .modelId(item.getModelId())
                    .modelName(led != null ? led.modelName() : null)
                    .stockQuantity(led != null ? led.stockQuantity() : null)
                    .specifications(specs)
                    .thumbnailUrl(componentProduct != null ? componentProduct.getThumbnailUrl() : null)
                    .unitPrice(componentProduct != null ? componentProduct.getBasePrice() : null)
                    .quantity(item.getQuantity())
                    .build();
        }

        CharacterVersionSnapshot character = item.getVersionId() != null
                ? bundleCharacterVersions.get(item.getVersionId())
                : null;
        Long componentProductId = character != null ? character.productId() : null;
        ProductEntity componentProduct = componentProductId != null ? safeProducts.get(componentProductId) : null;
        String previewGifUrl = character != null ? character.previewGifUrl() : null;
        String thumbnailUrl = componentProduct != null && componentProduct.getThumbnailUrl() != null
                ? componentProduct.getThumbnailUrl()
                : previewGifUrl;
        return ProductDetailResponse.BundleItemDetail.builder()
                .itemType(BundleItemType.CHARACTER)
                .productId(componentProductId)
                .versionId(item.getVersionId())
                .characterId(character != null ? character.characterId() : null)
                .characterName(character != null ? character.characterName() : null)
                .versionNumber(character != null ? character.versionNumber() : null)
                .previewGifUrl(previewGifUrl)
                .thumbnailUrl(thumbnailUrl)
                .unitPrice(componentProduct != null ? componentProduct.getBasePrice() : null)
                .quantity(item.getQuantity())
                .build();
    }

    private ProductDetailResponse.SubscriptionDetail toSubscriptionDetail(
            SubscriptionDetailEntity subscriptionDetail) {
        if (subscriptionDetail == null) {
            return null;
        }
        Map<String, Object> features = subscriptionDetail.getFeatures() != null
                ? new LinkedHashMap<>(subscriptionDetail.getFeatures())
                : Collections.emptyMap();
        return ProductDetailResponse.SubscriptionDetail.builder()
                .subscriptionDetailId(subscriptionDetail.getSubscriptionDetailId())
                .planCode(subscriptionDetail.getPlanCode())
                .planName(subscriptionDetail.getPlanName())
                .isLifetime(subscriptionDetail.isLifetime())
                .durationDays(subscriptionDetail.getDurationDays())
                .durationSeconds(subscriptionDetail.getEffectiveDurationSeconds())
                .memberTier(subscriptionDetail.getMemberTier())
                .allAccessCharacters(false)
                .maxCommissionRevisions(subscriptionDetail.getMaxCommissionRevisions())
                .maxMobileProfiles(subscriptionDetail.getMaxMobileProfiles())
                .maxDiyDesigns(subscriptionDetail.getMaxDiyDesigns())
                .features(features)
                .perksDescription(subscriptionDetail.getPerksDescription())
                .build();
    }
}
