package com.lumintra.backend.commerce.domain.service;

import com.lumintra.backend.commerce.domain.model.FulfillmentDeviceSnapshot;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Domain port for verifying LED hardware units and transitioning their inventory status
 * during order packaging and fulfillment.
 */
public interface LedInstanceFulfillmentPort {

    default Optional<Long> findModelIdByProductId(Long productId) {
        return Optional.ofNullable(productId);
    }

    /**
     * Resolves the physical LED instance by serial number, validates that
     * it exists, is currently IN_STOCK, and matches the expected hardware model ID.
     * Transitions its status from IN_STOCK to IN_TRANSIT atomically without binding
     * to a customer account or activating warranty.
     *
     * @param serialNumber hardware serial number
     * @param expectedModelId expected LED model ID from the order line item
     * @return snapshot of the resolved and transitioned LED instance
     */
    FulfillmentDeviceSnapshot linkAndMarkInTransit(
            String serialNumber,
            Long expectedModelId
    );

    /**
     * Verifies the signed factory QR payload via HMAC-SHA256, resolves the physical LED instance
     * by its verified (serialNumber, macAddress) pair, validates that it is currently IN_STOCK
     * and matches the expected hardware model ID, and atomically transitions it to IN_TRANSIT
     * without binding to a customer account or activating warranty.
     *
     * @param qrPayload compact signed factory QR JSON payload
     * @param expectedModelId expected LED model ID from the order line item
     * @return snapshot of the resolved and transitioned LED instance
     */
    FulfillmentDeviceSnapshot linkByQrPayloadAndMarkInTransit(
            String qrPayload,
            Long expectedModelId
    );

    /**
     * Reverts an LED hardware unit from IN_TRANSIT or RETURNED back to IN_STOCK
     * (e.g. upon unlinking, cancellation, or intact return refund).
     *
     * @param instanceId hardware instance identifier
     */
    void releaseToStock(Long instanceId);

    /**
     * Transitions linked LED hardware units from IN_TRANSIT to RETURNED when delivery fails
     * or the parcel is returned to the warehouse.
     */
    default int markReturned(Collection<Long> instanceIds) {
        return 0;
    }

    /**
     * Transitions damaged LED hardware units from IN_TRANSIT or RETURNED to DECOMMISSIONED
     * during staff return inspection.
     */
    default int markDecommissioned(Collection<Long> instanceIds) {
        return 0;
    }

    /**
     * Transitions intact returned LED hardware units from RETURNED back to IN_TRANSIT
     * when staff prepares the order for redelivery.
     */
    default int markInTransitForRedelivery(Collection<Long> instanceIds) {
        return 0;
    }

    /**
     * PERF-05: up to {@code limit} IN_STOCK units of a model (fulfillment screen candidates), lowest id first.
     */
    default List<FulfillmentDeviceSnapshot> findInStockDevices(Long modelId, int limit) {
        return List.of();
    }

    /** PERF-05: number of IN_STOCK units of a model. */
    default long countInStockDevices(Long modelId) {
        return 0L;
    }

    /** PERF-05: snapshots of specific units (devices already linked to an order). */
    default List<FulfillmentDeviceSnapshot> findDevicesByInstanceIds(Collection<Long> instanceIds) {
        return List.of();
    }
}
