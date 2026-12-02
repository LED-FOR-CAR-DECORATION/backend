package com.lumintra.backend.store.application;

import com.lumintra.backend.store.api.response.RecommendedProductResponse;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.BundleComposition;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.CustomerRecommendationProfile;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GetCartRecommendationsUseCase {

    public static final int DEFAULT_LIMIT = 8;
    public static final int MAX_LIMIT = 12;

    private final StoreRecommendationQueryRepository recommendationQueryRepository;
    private final ProductRepository productRepository;
    private final SubscriptionDetailRepository subscriptionDetailRepository;
    private final ProductMapper productMapper;

    @Transactional(readOnly = true)
    public List<RecommendedProductResponse> execute(Long customerId, Collection<Long> requestedCartProductIds, Integer limit) {
        if (customerId == null) {
            throw new IllegalArgumentException("Authenticated customerId is required for cart recommendations.");
        }
        int effectiveLimit = normalizeLimit(limit);

        List<ProductEntity> publishedProducts = productRepository.findAllWithTagsByStatus(ProductStatus.PUBLISHED);
        if (publishedProducts.isEmpty()) {
            return List.of();
        }

        Map<Long, ProductEntity> publishedById = publishedProducts.stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity(), (a, b) -> a));

        CustomerRecommendationProfile profile = recommendationQueryRepository.loadCustomerRecommendationProfile(customerId);
        Map<Long, BundleComposition> bundlesByProductId = recommendationQueryRepository.findAllBundleCompositionByProductId();
        Map<Long, Long> ledStockByProductId = recommendationQueryRepository.findPublishedLedStockByProductId();
        Map<Long, Long> bundleStockByProductId = recommendationQueryRepository.findPublishedBundleStockByProductId();
        Map<Long, Long> hardwareStockByProductId = new HashMap<>();
        if (ledStockByProductId != null) {
            hardwareStockByProductId.putAll(ledStockByProductId);
        }
        if (bundleStockByProductId != null) {
            hardwareStockByProductId.putAll(bundleStockByProductId);
        }
        Map<Long, Long> salesCounts = recommendationQueryRepository.findAllPublishedSalesCounts();

        Set<Long> effectiveCartIds = new HashSet<>();
        if (requestedCartProductIds != null) {
            requestedCartProductIds.stream().filter(Objects::nonNull).filter(id -> id > 0).forEach(effectiveCartIds::add);
        }
        effectiveCartIds.addAll(profile.dbCartProductIds());

        Map<Long, Long> coPurchasedCounts = recommendationQueryRepository.findCoPurchasedProductCounts(effectiveCartIds);

        List<Long> subProductIds = publishedProducts.stream()
                .filter(p -> p.getProductType() == ProductType.SUBSCRIPTION)
                .map(ProductEntity::getProductId)
                .toList();
        Map<Long, SubscriptionDetailEntity> subscriptionsByProductId = subProductIds.isEmpty()
                ? Collections.emptyMap()
                : subscriptionDetailRepository.findByProductIdIn(subProductIds).stream()
                        .collect(Collectors.toMap(SubscriptionDetailEntity::getProductId, Function.identity(), (a, b) -> a));

        // Analyze cart composition & tag preferences from cart + ownership/purchase history
        boolean cartHasLed = false;
        boolean cartHasCharacter = false;
        Map<Long, Integer> cartTagWeights = new HashMap<>();
        for (Long cartProductId : effectiveCartIds) {
            ProductEntity cartProduct = publishedById.get(cartProductId);
            if (cartProduct == null) {
                continue;
            }
            if (cartProduct.getProductType() == ProductType.LED) {
                cartHasLed = true;
            } else if (cartProduct.getProductType() == ProductType.CHARACTER) {
                cartHasCharacter = true;
            } else if (cartProduct.getProductType() == ProductType.BUNDLE) {
                BundleComposition comp = bundlesByProductId.get(cartProductId);
                if (comp != null) {
                    if (comp.containsLed()) {
                        cartHasLed = true;
                    }
                    if (comp.containsCharacter()) {
                        cartHasCharacter = true;
                    }
                }
            }
            accumulateTagWeights(cartProduct, cartTagWeights, 1);
        }

        // Load tags for customer's history (owned characters + past purchased products)
        Set<Long> historyProductIds = new HashSet<>();
        historyProductIds.addAll(profile.ownedCharacterProductIds());
        historyProductIds.addAll(profile.purchasedProductIds());
        Map<Long, Integer> historyTagWeights = new HashMap<>();
        if (!historyProductIds.isEmpty()) {
            List<Long> missingHistoryIds = historyProductIds.stream()
                    .filter(id -> !publishedById.containsKey(id))
                    .toList();
            Map<Long, ProductEntity> extraHistoryById = missingHistoryIds.isEmpty()
                    ? Collections.emptyMap()
                    : productRepository.findAllWithTagsByProductIdIn(missingHistoryIds).stream()
                            .collect(Collectors.toMap(ProductEntity::getProductId, Function.identity(), (a, b) -> a));
            for (Long historyId : historyProductIds) {
                ProductEntity historyProduct = publishedById.getOrDefault(historyId, extraHistoryById.get(historyId));
                if (historyProduct != null) {
                    int weight = profile.ownedCharacterProductIds().contains(historyId) ? 2 : 1;
                    accumulateTagWeights(historyProduct, historyTagWeights, weight);
                }
            }
        }

        boolean customerHasAnyLed = cartHasLed || profile.hasOwnedLedDevice();
        boolean customerHasAnyCharacter = cartHasCharacter
                || !profile.ownedCharacterProductIds().isEmpty()
                || !profile.ownedCharacterVersionIds().isEmpty()
                || profile.hasAllAccessCharacters();

        List<ScoredCandidate> scored = new ArrayList<>();
        for (ProductEntity candidate : publishedProducts) {
            Long productId = candidate.getProductId();
            if (effectiveCartIds.contains(productId)) {
                continue;
            }
            if (shouldExcludeOwnedOrUnavailable(candidate, profile, bundlesByProductId, hardwareStockByProductId, subscriptionsByProductId)) {
                continue;
            }

            long soldCount = salesCounts.getOrDefault(productId, 0L);
            long coBuyCount = coPurchasedCounts.getOrDefault(productId, 0L);
            BundleComposition bundleComp = bundlesByProductId.get(productId);

            int score = 0;
            String topReason = null;
            int topReasonScore = -1;

            // 1. Cross-sell based on ownership & cart contents
            if (customerHasAnyCharacter && !customerHasAnyLed
                    && (candidate.getProductType() == ProductType.LED
                    || (candidate.getProductType() == ProductType.BUNDLE && bundleComp != null && bundleComp.containsLed()))) {
                int delta = 42;
                score += delta;
                if (delta > topReasonScore) {
                    topReasonScore = delta;
                    topReason = "Cần bảng LED để trình chiếu nhân vật";
                }
            } else if (customerHasAnyLed && candidate.getProductType() == ProductType.CHARACTER) {
                int delta = cartHasLed ? 36 : 32;
                score += delta;
                if (delta > topReasonScore) {
                    topReasonScore = delta;
                    topReason = cartHasLed
                            ? "Mua kèm cho bảng LED trong giỏ"
                            : "Phù hợp với bảng LED bạn sở hữu";
                }
            } else if (customerHasAnyLed
                    && candidate.getProductType() == ProductType.BUNDLE
                    && bundleComp != null && bundleComp.containsCharacter() && !bundleComp.containsLed()) {
                int delta = 30;
                score += delta;
                if (delta > topReasonScore) {
                    topReasonScore = delta;
                    topReason = "Combo nhân vật tiết kiệm cho LED";
                }
            }

            // 2. Cart tag affinity
            TagMatch cartTagMatch = findBestTagMatch(candidate, cartTagWeights);
            if (cartTagMatch.totalWeight() > 0) {
                int delta = Math.min(36, cartTagMatch.totalWeight() * 18);
                score += delta;
                if (delta > topReasonScore && cartTagMatch.topTagName() != null) {
                    topReasonScore = delta;
                    topReason = "Cùng chủ đề #" + cartTagMatch.topTagName();
                }
            }

            // 3. History & owned character tag affinity
            TagMatch historyTagMatch = findBestTagMatch(candidate, historyTagWeights);
            if (historyTagMatch.totalWeight() > 0) {
                int delta = Math.min(34, historyTagMatch.totalWeight() * 12);
                score += delta;
                if (delta > topReasonScore && historyTagMatch.topTagName() != null) {
                    topReasonScore = delta;
                    topReason = "Hợp gu #" + historyTagMatch.topTagName() + " từ lịch sử mua";
                }
            }

            // 4. Co-purchase signal
            if (coBuyCount > 0) {
                int delta = (int) Math.min(28, coBuyCount * 10);
                score += delta;
                if (delta > topReasonScore) {
                    topReasonScore = delta;
                    topReason = "Thường được mua cùng";
                }
            }

            // 5. Sales popularity baseline
            int popularityDelta = (int) Math.min(22, soldCount * 2);
            score += popularityDelta;
            if (topReason == null && soldCount > 0) {
                topReason = "Bán chạy trên cửa hàng";
            }

            // 6. Small novelty boost if never purchased before
            if (!profile.purchasedProductIds().contains(productId)) {
                score += 4;
            }

            if (topReason == null) {
                topReason = "Gợi ý dành cho bạn";
            }

            scored.add(new ScoredCandidate(candidate, score, soldCount, topReason));
        }

        scored.sort(Comparator
                .comparingInt(ScoredCandidate::score).reversed()
                .thenComparing(Comparator.comparingLong(ScoredCandidate::soldCount).reversed())
                .thenComparing(c -> c.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(c -> c.product().getProductId(), Comparator.reverseOrder()));

        return scored.stream()
                .limit(effectiveLimit)
                .map(c -> productMapper.toRecommendedProductResponse(
                        c.product(),
                        c.soldCount(),
                        hardwareStockByProductId.get(c.product().getProductId()),
                        null,
                        c.reason(),
                        null,
                        null,
                        subscriptionsByProductId.get(c.product().getProductId())
                ))
                .toList();
    }

    private boolean shouldExcludeOwnedOrUnavailable(
            ProductEntity candidate,
            CustomerRecommendationProfile profile,
            Map<Long, BundleComposition> bundlesByProductId,
            Map<Long, Long> hardwareStockByProductId,
            Map<Long, SubscriptionDetailEntity> subscriptionsByProductId) {
        Long productId = candidate.getProductId();
        ProductType type = candidate.getProductType();

        if (type == ProductType.LED) {
            long stock = hardwareStockByProductId.getOrDefault(productId, 0L);
            return stock <= 0;
        }

        if (type == ProductType.CHARACTER) {
            return profile.hasAllAccessCharacters()
                    || profile.ownedCharacterProductIds().contains(productId);
        }

        if (type == ProductType.SUBSCRIPTION) {
            if (profile.activeSubscriptionProductIds().contains(productId)) {
                return true;
            }
            SubscriptionDetailEntity sub = subscriptionsByProductId.get(productId);
            return sub != null && sub.isAllAccessCharacters() && profile.hasAllAccessCharacters();
        }

        if (type == ProductType.BUNDLE) {
            BundleComposition comp = bundlesByProductId.get(productId);
            if (comp != null && comp.containsLed()) {
                Long bundleStock = hardwareStockByProductId.get(productId);
                if (bundleStock != null && bundleStock <= 0) {
                    return true;
                }
            }
            if (comp != null && !comp.containsLed() && comp.containsCharacter()) {
                // Complete-Your-Bundle: exclude character-only bundles only when customer permanently owns ALL characters.
                boolean hasVersionIds = !comp.characterVersionIds().isEmpty();
                boolean hasCharProductIds = !comp.characterProductIds().isEmpty();
                boolean allVersionsOwned = hasVersionIds
                        && profile.ownedCharacterVersionIds().containsAll(comp.characterVersionIds());
                boolean allCharProductsOwned = hasCharProductIds
                        && profile.ownedCharacterProductIds().containsAll(comp.characterProductIds());
                if (allVersionsOwned || (!hasVersionIds && allCharProductsOwned)) {
                    return true;
                }
            }
        }

        return false;
    }

    private void accumulateTagWeights(ProductEntity product, Map<Long, Integer> weights, int increment) {
        if (product.getTags() == null) {
            return;
        }
        for (TagEntity tag : product.getTags()) {
            if (tag != null && tag.getTagId() != null) {
                weights.merge(tag.getTagId(), increment, Integer::sum);
            }
        }
    }

    private TagMatch findBestTagMatch(ProductEntity candidate, Map<Long, Integer> targetTagWeights) {
        if (candidate.getTags() == null || candidate.getTags().isEmpty() || targetTagWeights.isEmpty()) {
            return new TagMatch(0, null);
        }
        int totalWeight = 0;
        int bestWeight = 0;
        String bestTagName = null;
        for (TagEntity tag : candidate.getTags()) {
            if (tag == null || tag.getTagId() == null) {
                continue;
            }
            int weight = targetTagWeights.getOrDefault(tag.getTagId(), 0);
            if (weight > 0) {
                totalWeight += weight;
                if (weight > bestWeight) {
                    bestWeight = weight;
                    bestTagName = tag.getName();
                }
            }
        }
        return new TagMatch(totalWeight, bestTagName);
    }

    private static int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(MAX_LIMIT, limit));
    }

    private record TagMatch(int totalWeight, String topTagName) {}

    private record ScoredCandidate(
            ProductEntity product,
            int score,
            long soldCount,
            String reason
    ) {}
}
