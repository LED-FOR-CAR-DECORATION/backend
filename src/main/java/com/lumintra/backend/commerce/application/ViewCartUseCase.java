package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.response.CartResponse;
import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.domain.service.CartItemAvailabilityService;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CartEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CartItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.mapper.CartMapper;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CartItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CartRepository;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ViewCartUseCase {

    private static final Logger log = LoggerFactory.getLogger(ViewCartUseCase.class);

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductLookupService productLookupService;
    private final CartItemAvailabilityService cartItemAvailabilityService;
    private final CartMapper cartMapper;

    @Transactional
    public CartResponse execute(Long customerId) {
        Optional<CartEntity> existingCart = cartRepository.findByCustomerId(customerId);
        boolean initialized = existingCart.isEmpty();

        CartEntity cart = existingCart.orElseGet(() -> cartRepository.save(CartEntity.create(customerId)));

        List<CartItemEntity> items = initialized
                ? Collections.emptyList()
                : cartItemRepository.findAllByCart_CartIdOrderByAddedAtDesc(cart.getCartId());

        Map<Long, ProductSnapshot> productsById = items.isEmpty()
                ? Collections.emptyMap()
                : productLookupService.findSnapshotsByIds(
                        items.stream().map(CartItemEntity::getProductId).collect(Collectors.toSet()));

        Map<Long, Long> availableStocksByProductId = items.isEmpty()
                ? Collections.emptyMap()
                : cartItemAvailabilityService.resolveAvailableStocks(productsById);

        List<CartResponse.CartStockAdjustment> stockAdjustments = reconcileCartWithStock(
                cart, items, productsById, availableStocksByProductId);

        Map<Long, AvailabilityCheckResult> availabilityByItemId = items.stream()
                .collect(Collectors.toMap(
                        CartItemEntity::getCartItemId,
                        item -> cartItemAvailabilityService.evaluate(
                                customerId,
                                productsById.get(item.getProductId()),
                                item.getQuantity()
                        )
                ));

        Map<Long, BigDecimal> effectiveUnitPricesByProductId = new HashMap<>();
        productsById.forEach((productId, product) -> effectiveUnitPricesByProductId.put(
                productId, cartItemAvailabilityService.resolveEffectiveUnitPrice(customerId, product)));

        log.info("Shopping cart viewed [customerId={}] [cartId={}] [itemCount={}] [initialized={}] [adjustments={}]",
                customerId, cart.getCartId(), items.size(), initialized, stockAdjustments.size());

        return cartMapper.toCartResponse(
                cart,
                items,
                productsById,
                availabilityByItemId,
                effectiveUnitPricesByProductId,
                cartItemAvailabilityService.resolveLimits(productsById),
                availableStocksByProductId,
                stockAdjustments);
    }

    private List<CartResponse.CartStockAdjustment> reconcileCartWithStock(
            CartEntity cart,
            List<CartItemEntity> items,
            Map<Long, ProductSnapshot> productsById,
            Map<Long, Long> availableStocksByProductId) {
        if (items.isEmpty() || availableStocksByProductId.isEmpty()) {
            return Collections.emptyList();
        }

        List<CartResponse.CartStockAdjustment> adjustments = new ArrayList<>();
        boolean cartModified = false;

        for (CartItemEntity item : items) {
            ProductSnapshot product = productsById.get(item.getProductId());
            if (product == null || product.status() != ProductStatus.PUBLISHED) {
                continue;
            }
            Long availableStockLong = availableStocksByProductId.get(item.getProductId());
            if (availableStockLong == null) {
                continue;
            }

            int availableStock = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, availableStockLong));
            int currentQuantity = item.getQuantity();

            if (currentQuantity > availableStock) {
                item.updateQuantityAndPrice(availableStock, null);
                cartItemRepository.save(item);
                cartModified = true;

                String reason = availableStock == 0
                        ? CartResponse.CartStockAdjustment.REASON_OUT_OF_STOCK
                        : CartResponse.CartStockAdjustment.REASON_REDUCED;
                adjustments.add(CartResponse.CartStockAdjustment.builder()
                        .cartItemId(item.getCartItemId())
                        .productId(product.productId())
                        .productName(product.productName())
                        .previousQuantity(currentQuantity)
                        .newQuantity(availableStock)
                        .availableStock(availableStock)
                        .reason(reason)
                        .build());

                log.info("Auto-adjusted cart item to match stock [cartId={}] [cartItemId={}] [productId={}] [from={}] [to={}] [reason={}]",
                        cart.getCartId(), item.getCartItemId(), product.productId(), currentQuantity, availableStock, reason);
            } else if (currentQuantity == 0 && availableStock > 0) {
                // Restocked after a previous system out-of-stock adjustment: restore to 1 unit.
                item.updateQuantityAndPrice(1, null);
                cartItemRepository.save(item);
                cartModified = true;
            }
        }

        if (cartModified) {
            cart.touch();
            cartRepository.save(cart);
        }

        return adjustments;
    }
}
