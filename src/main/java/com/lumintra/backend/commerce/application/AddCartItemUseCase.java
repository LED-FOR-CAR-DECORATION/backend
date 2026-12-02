package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.request.AddCartItemRequest;
import com.lumintra.backend.commerce.api.response.CartResponse;
import com.lumintra.backend.commerce.domain.model.AvailabilityCheckResult;
import com.lumintra.backend.commerce.domain.service.CartItemAvailabilityService;
import com.lumintra.backend.commerce.domain.service.ProductAvailabilityPort;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CartEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CartItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.mapper.CartMapper;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CartItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CartRepository;
import com.lumintra.backend.shared.exception.commerce.DigitalItemQuantityLimitException;
import com.lumintra.backend.shared.exception.commerce.InsufficientStockException;
import com.lumintra.backend.shared.exception.commerce.ProductAlreadyOwnedException;
import com.lumintra.backend.shared.exception.commerce.ProductNotAvailableException;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AddCartItemUseCase {

    private static final Logger log = LoggerFactory.getLogger(AddCartItemUseCase.class);

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductLookupService productLookupService;
    private final ProductAvailabilityPort productAvailabilityPort;
    private final CartItemAvailabilityService cartItemAvailabilityService;
    private final CartMapper cartMapper;

    @Transactional
    public CartResponse execute(Long customerId, AddCartItemRequest request) {
        ProductSnapshot product = productLookupService.findSnapshotById(request.productId())
                .orElseThrow(() -> new ProductNotAvailableException("Product not found or unavailable for purchase."));

        if (product.status() != ProductStatus.PUBLISHED) {
            throw new ProductNotAvailableException("Product is not published for purchase.");
        }

        CartEntity cart = cartRepository.findByCustomerId(customerId)
                .orElseGet(() -> cartRepository.save(CartEntity.create(customerId)));

        Optional<CartItemEntity> existingItemOpt = cartItemRepository.findByCart_CartIdAndProductId(cart.getCartId(),
                product.productId());

        if (product.productType() == ProductType.CHARACTER || product.productType() == ProductType.SUBSCRIPTION) {
            handleDigitalProduct(customerId, cart, product, request.quantity(), existingItemOpt);
        } else if (product.productType() == ProductType.LED) {
            handleLedProduct(cart, product, request.quantity(), existingItemOpt);
        } else if (product.productType() == ProductType.BUNDLE) {
            handleBundleProduct(customerId, cart, product, request.quantity(), existingItemOpt);
        } else {
            throw new ProductNotAvailableException("Unsupported product type.");
        }

        cart.touch();
        CartEntity savedCart = cartRepository.save(cart);

        List<CartItemEntity> allItems = cartItemRepository
                .findAllByCart_CartIdOrderByAddedAtDesc(savedCart.getCartId());
        Map<Long, ProductSnapshot> productsById = productLookupService.findSnapshotsByIds(
                allItems.stream().map(CartItemEntity::getProductId).collect(Collectors.toSet()));

        Map<Long, AvailabilityCheckResult> availabilityByItemId = allItems.stream()
                .collect(Collectors.toMap(
                        CartItemEntity::getCartItemId,
                        item -> cartItemAvailabilityService.evaluate(
                                customerId,
                                productsById.get(item.getProductId()),
                                item.getQuantity())));

        Map<Long, BigDecimal> effectiveUnitPricesByProductId = new HashMap<>();
        productsById.forEach((productId, prod) -> effectiveUnitPricesByProductId.put(
                productId, cartItemAvailabilityService.resolveEffectiveUnitPrice(customerId, prod)));

        log.info("Cart item added [customerId={}] [cartId={}] [productId={}] [requestedQuantity={}]",
                customerId, savedCart.getCartId(), product.productId(), request.quantity());

        return cartMapper.toCartResponse(
                savedCart, allItems, productsById, availabilityByItemId, effectiveUnitPricesByProductId,
                cartItemAvailabilityService.resolveLimits(productsById),
                cartItemAvailabilityService.resolveAvailableStocks(productsById));
    }

    private void handleDigitalProduct(
            Long customerId,
            CartEntity cart,
            ProductSnapshot product,
            int requestedQuantity,
            Optional<CartItemEntity> existingItemOpt) {
        if (productAvailabilityPort.isDigitalProductOwned(customerId, product.productId(), product.productType())) {
            throw new ProductAlreadyOwnedException("Customer already owns this digital product.");
        }

        if (requestedQuantity > 1 || existingItemOpt.isPresent()) {
            throw new DigitalItemQuantityLimitException("Bạn chỉ có thể mua tối đa 1 Character mỗi tài khoảng");
        }

        BigDecimal effectivePrice = cartItemAvailabilityService.resolveEffectiveUnitPrice(customerId, product);
        cartItemRepository.save(CartItemEntity.create(cart, product.productId(), 1, effectivePrice));
    }

    private void handleLedProduct(
            CartEntity cart,
            ProductSnapshot product,
            int requestedQuantity,
            Optional<CartItemEntity> existingItemOpt) {
        int newQuantity = existingItemOpt.map(CartItemEntity::getQuantity).orElse(0) + requestedQuantity;
        if (!productAvailabilityPort.hasSufficientLedStock(product.productId(), newQuantity)) {
            throw buildInsufficientStockException(product, "Requested LED quantity exceeds available stock.");
        }

        validateCombinedHardwareStockForCart(cart, product, newQuantity);
        upsertCartItem(cart, product, newQuantity, existingItemOpt);
    }

    private void handleBundleProduct(
            Long customerId,
            CartEntity cart,
            ProductSnapshot product,
            int requestedQuantity,
            Optional<CartItemEntity> existingItemOpt) {
        int newQuantity = existingItemOpt.map(CartItemEntity::getQuantity).orElse(0) + requestedQuantity;
        AvailabilityCheckResult availability = cartItemAvailabilityService.evaluate(customerId, product, newQuantity);

        if (!availability.available()) {
            String reason = availability.unavailableReason();
            if (AvailabilityCheckResult.REASON_ALREADY_OWNED.equals(reason)) {
                throw new ProductAlreadyOwnedException("Bạn đã sở hữu toàn bộ nhân vật trong gói sản phẩm này.");
            }
            if (AvailabilityCheckResult.REASON_OUT_OF_STOCK.equals(reason)) {
                throw buildInsufficientStockException(product, "Requested bundle quantity exceeds available hardware stock.");
            }
            if (AvailabilityCheckResult.REASON_QUANTITY_LIMIT.equals(reason)) {
                throw new DigitalItemQuantityLimitException("This bundle includes a character, so it can only be bought once per order.");
            }
            throw new ProductNotAvailableException("Bundle is unavailable or outside its active window.");
        }

        validateCombinedHardwareStockForCart(cart, product, newQuantity);
        BigDecimal effectivePrice = cartItemAvailabilityService.resolveEffectiveUnitPrice(customerId, product);
        upsertCartItem(cart, product, newQuantity, effectivePrice, existingItemOpt);
    }

    private void validateCombinedHardwareStockForCart(CartEntity cart, ProductSnapshot product, int newQuantity) {
        if (cart == null || cart.getCartId() == null) {
            return;
        }
        Map<Long, Long> requiredPerUnit = productAvailabilityPort.findRequiredLedModelsPerUnit(product);
        if (requiredPerUnit == null || requiredPerUnit.isEmpty()) {
            return;
        }
        List<CartItemEntity> existingItems = cartItemRepository.findAllByCart_CartIdOrderByAddedAtDesc(cart.getCartId());
        if (existingItems == null || existingItems.isEmpty()) {
            return;
        }
        Map<Long, ProductSnapshot> existingProducts = productLookupService.findSnapshotsByIds(
                existingItems.stream().map(CartItemEntity::getProductId).collect(Collectors.toSet()));
        cartItemAvailabilityService.validateCombinedCartHardwareStock(existingItems, existingProducts, product, newQuantity);
    }

    private InsufficientStockException buildInsufficientStockException(ProductSnapshot product, String fallbackMessage) {
        Optional<Long> availableOpt = cartItemAvailabilityService.resolveAvailableStock(product);
        if (availableOpt.isEmpty()) {
            return new InsufficientStockException(fallbackMessage);
        }
        long available = Math.max(0L, availableOpt.get());
        if (available <= 0L) {
            return new InsufficientStockException("Sản phẩm hiện đã hết hàng.");
        }
        return new InsufficientStockException(
                "Số lượng yêu cầu vượt quá tồn kho hiện có (còn " + available + " sản phẩm).");
    }

    private void upsertCartItem(
            CartEntity cart,
            ProductSnapshot product,
            int newQuantity,
            Optional<CartItemEntity> existingItemOpt) {
        upsertCartItem(cart, product, newQuantity, product.basePrice(), existingItemOpt);
    }

    private void upsertCartItem(
            CartEntity cart,
            ProductSnapshot product,
            int newQuantity,
            BigDecimal unitPrice,
            Optional<CartItemEntity> existingItemOpt) {
        if (existingItemOpt.isPresent()) {
            CartItemEntity existing = existingItemOpt.get();
            existing.updateQuantityAndPrice(newQuantity, unitPrice);
            cartItemRepository.save(existing);
        } else {
            cartItemRepository.save(CartItemEntity.create(cart, product.productId(), newQuantity, unitPrice));
        }
    }
}
