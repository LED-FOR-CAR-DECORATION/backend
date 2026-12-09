package com.lumintra.backend.commerce.infrastructure.persistence.entity;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.shared.exception.commerce.OrderStatusTransitionException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "\"order\"")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "delivery_address_id")
    private Long deliveryAddressId;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "shipping_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, length = 20)
    private OrderType orderType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static OrderEntity createPendingPayment(
            Long customerId,
            Long deliveryAddressId,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal totalAmount,
            OrderType orderType,
            Instant expiresAt) {
        OrderEntity entity = new OrderEntity();
        entity.setCustomerId(customerId);
        entity.setDeliveryAddressId(deliveryAddressId);
        entity.setSubtotal(subtotal);
        entity.setShippingFee(shippingFee);
        entity.setTotalAmount(totalAmount);
        entity.setOrderType(orderType);
        entity.setStatus(OrderStatus.PENDING_PAYMENT);
        entity.setExpiresAt(expiresAt);
        return entity;
    }

    public static OrderEntity of(
            Long orderId,
            Long customerId,
            Long deliveryAddressId,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal totalAmount,
            OrderType orderType,
            OrderStatus status,
            Instant expiresAt) {
        OrderEntity entity = createPendingPayment(
                customerId,
                deliveryAddressId,
                subtotal,
                shippingFee,
                totalAmount,
                orderType,
                expiresAt
        );
        entity.setOrderId(orderId);
        entity.setStatus(status);
        return entity;
    }

    public boolean isOwnedBy(Long userId) {
        return userId != null && Objects.equals(this.customerId, userId);
    }

    public boolean canStaffTransitionTo(OrderStatus targetStatus) {
        if (this.status == null || targetStatus == null) {
            return false;
        }
        return switch (this.status) {
            case PENDING_PAYMENT -> targetStatus == OrderStatus.CANCELED;
            case DELIVERY_FAILED -> targetStatus == OrderStatus.PROCESSING
                    || targetStatus == OrderStatus.REFUND;
            case REFUND -> targetStatus == OrderStatus.REFUNDED;
            // DELIVERED -> COMPLETED is handled by customer delivery confirmation (COM-15)
            default -> false;
        };
    }

    public void validateStaffTransition(OrderStatus targetStatus) {
        if (!canStaffTransitionTo(targetStatus)) {
            throw new OrderStatusTransitionException(
                    "Cannot transition order status from " + this.status + " to " + targetStatus + ".");
        }
    }

    public void transitionStatusByStaff(OrderStatus targetStatus) {
        validateStaffTransition(targetStatus);
        this.status = targetStatus;
    }

    public boolean canCustomerConfirmDelivery() {
        return this.status == OrderStatus.DELIVERED;
    }

    public void validateCustomerConfirmDelivery() {
        if (!canCustomerConfirmDelivery()) {
            throw new OrderStatusTransitionException(
                    "Cannot confirm delivery for order with status " + this.status
                            + ". Only DELIVERED orders can be confirmed.");
        }
    }

    public boolean canDispatchToCarrier() {
        return this.status == OrderStatus.PROCESSING || this.status == OrderStatus.PARTIALLY_FULFILLED;
    }

    public void validateDispatchEligibility() {
        if (!canDispatchToCarrier()) {
            throw new OrderStatusTransitionException(
                    "Cannot dispatch order with status " + this.status
                            + ". Only PROCESSING or PARTIALLY_FULFILLED orders can be dispatched.");
        }
    }

    public boolean canCustomerCancel() {
        // PARTIALLY_FULFILLED: a paid mixed order whose characters are granted but whose LED is not packed yet.
        return this.status == OrderStatus.PENDING_PAYMENT
                || this.status == OrderStatus.PROCESSING
                || this.status == OrderStatus.PARTIALLY_FULFILLED;
    }

    public OrderStatus resolveCustomerCancelTargetStatus() {
        if (this.status == OrderStatus.PENDING_PAYMENT) {
            return OrderStatus.CANCELED;
        }
        if (this.status == OrderStatus.PROCESSING || this.status == OrderStatus.PARTIALLY_FULFILLED) {
            return OrderStatus.REFUND;
        }
        throw new OrderStatusTransitionException(
                "Cannot cancel order with status " + this.status
                        + ". Only PENDING_PAYMENT, PROCESSING or PARTIALLY_FULFILLED orders can be cancelled.");
    }

    public void validateCustomerCancel() {
        if (!canCustomerCancel()) {
            throw new OrderStatusTransitionException(
                    "Cannot cancel order with status " + this.status
                            + ". Only PENDING_PAYMENT, PROCESSING or PARTIALLY_FULFILLED orders can be cancelled.");
        }
    }

    public OrderStatus resolvePaymentSuccessTargetStatus() {
        if (this.orderType == OrderType.DIGITAL || this.orderType == OrderType.SUBSCRIPTION) {
            return OrderStatus.COMPLETED;
        }
        if (this.orderType == OrderType.MIXED) {
            return OrderStatus.PARTIALLY_FULFILLED;
        }
        return OrderStatus.PROCESSING;
    }

    public static OrderStatus resolvePaymentSuccessTargetStatus(boolean hasPhysicalGoods, boolean hasDigitalGoods) {
        if (!hasPhysicalGoods) {
            return OrderStatus.COMPLETED;
        }
        return hasDigitalGoods ? OrderStatus.PARTIALLY_FULFILLED : OrderStatus.PROCESSING;
    }

    public boolean canMarkPaid() {
        return this.status == OrderStatus.PENDING_PAYMENT;
    }

    public void validatePaymentSuccessTransition() {
        if (!canMarkPaid()) {
            throw new OrderStatusTransitionException(
                    "Cannot mark order as paid from status " + this.status
                            + ". Only PENDING_PAYMENT orders can transition to paid status.");
        }
    }

    public void markPaid() {
        validatePaymentSuccessTransition();
        this.status = resolvePaymentSuccessTargetStatus();
    }
}
