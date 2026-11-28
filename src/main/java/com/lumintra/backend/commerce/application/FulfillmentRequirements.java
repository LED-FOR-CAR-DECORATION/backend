package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.shared.exception.commerce.OrderFulfillmentException;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.BundleSnapshot;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

/**
 * How many LED units an order line needs and of which model. Shared by device linking (which enforces it) and
 * PERF-05 fulfillment options (which shows it), so both screens agree.
 */
final class FulfillmentRequirements {

    private FulfillmentRequirements() {}

    /**
     * @param explicitModelId     model of the primary LED of a bundle (null for an LED product)
     * @param fallbackLedProductId LED product id whose model must be looked up (null for a bundle)
     * @param requiredCount       units the link endpoint accepts for this line
     * @param bundleLedModelIds   every LED model of the bundle (empty for an LED product)
     */
    record Requirement(Long explicitModelId, Long fallbackLedProductId, long requiredCount, List<Long> bundleLedModelIds) {}

    /** @throws OrderFulfillmentException when the line carries no physical LED hardware */
    static Requirement resolve(OrderItemEntity orderItem, ProductSnapshot product, BundleLookupService bundleLookupService) {
        if (product.productType() == ProductType.LED) {
            return new Requirement(null, product.productId(), orderItem.getQuantity(), List.of());
        }

        if (product.productType() == ProductType.BUNDLE) {
            BundleSnapshot bundle = bundleLookupService.findByProductId(product.productId())
                    .orElseThrow(() -> new OrderFulfillmentException(
                            HttpStatus.BAD_REQUEST,
                            "PHYSICAL_HARDWARE_NOT_REQUIRED",
                            "Bundle information not found for product: " + product.productId()
                    ));

            List<BundleSnapshot.BundleItemSnapshot> ledItems = bundle.items() != null
                    ? bundle.items().stream()
                    .filter(bi -> bi.itemType() == BundleItemType.LED && bi.modelId() != null)
                    .toList()
                    : List.of();

            if (ledItems.isEmpty()) {
                throw new OrderFulfillmentException(
                        HttpStatus.BAD_REQUEST,
                        "PHYSICAL_HARDWARE_NOT_REQUIRED",
                        "OrderItem " + orderItem.getOrderItemId() + " does not contain physical LED hardware."
                );
            }

            BundleSnapshot.BundleItemSnapshot primaryLed = ledItems.getFirst();
            long requiredCount = (long) primaryLed.quantity() * orderItem.getQuantity();
            List<Long> modelIds = ledItems.stream().map(BundleSnapshot.BundleItemSnapshot::modelId).distinct().toList();
            return new Requirement(primaryLed.modelId(), null, requiredCount, modelIds);
        }

        throw new OrderFulfillmentException(
                HttpStatus.BAD_REQUEST,
                "PHYSICAL_HARDWARE_NOT_REQUIRED",
                "OrderItem " + orderItem.getOrderItemId() + " is a digital item and does not require physical hardware fulfillment."
        );
    }

    /** Same as {@link #resolve} but empty instead of throwing for lines without LED hardware. */
    static Optional<Requirement> tryResolve(OrderItemEntity orderItem, ProductSnapshot product, BundleLookupService bundleLookupService) {
        if (product == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(resolve(orderItem, product, bundleLookupService));
        } catch (OrderFulfillmentException notHardware) {
            return Optional.empty();
        }
    }
}
