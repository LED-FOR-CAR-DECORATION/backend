package com.lumintra.backend.commerce.application.service;

import com.lumintra.backend.commerce.application.CancelOrderUseCase;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.payment.domain.event.PaymentExpiredEvent;
import com.lumintra.backend.payment.domain.model.PaymentTargetType;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Applies an expired order payment session to its order, in its own transaction: a PENDING_PAYMENT order whose
 * payment window has closed becomes CANCELED (orders have no EXPIRED status) and its reserved LED stock is released.
 * Paid, already-cancelled or otherwise advanced orders are never touched, so replayed events are harmless.
 */
@Service
@RequiredArgsConstructor
public class OrderPaymentExpiryHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentExpiryHandler.class);

    private final OrderRepository orderRepository;
    private final CancelOrderUseCase cancelOrderUseCase;

    public enum Outcome {
        /** PENDING_PAYMENT moved to CANCELED. */
        CANCELED,
        /** Not an order payment, order missing, no longer pending, or its payment window is still open. */
        IGNORED
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome handle(PaymentExpiredEvent event) {
        if (event == null || event.targetType() != PaymentTargetType.ORDER) {
            return Outcome.IGNORED;
        }
        Long orderId = event.targetId();
        if (orderId == null) {
            log.warn("Order payment expiry ignored: missing order id [paymentId={}] [paymentCode={}]",
                    event.paymentId(), event.paymentCode());
            return Outcome.IGNORED;
        }
        OrderEntity order = orderRepository.findById(orderId).orElse(null);
        if (order == null) {
            log.warn("Order payment expiry ignored: order not found [orderId={}] [paymentId={}]",
                    orderId, event.paymentId());
            return Outcome.IGNORED;
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.debug("Order payment expiry ignored: order is {} [orderId={}] [paymentId={}]",
                    order.getStatus(), orderId, event.paymentId());
            return Outcome.IGNORED;
        }
        Instant expiredAt = event.expiredAt() != null ? event.expiredAt() : Instant.now();
        if (order.getExpiresAt() != null && order.getExpiresAt().isAfter(expiredAt)) {
            log.warn("Order payment expiry ignored: order payment window still open [orderId={}] [paymentId={}]"
                            + " [orderExpiresAt={}] [paymentExpiredAt={}]",
                    orderId, event.paymentId(), order.getExpiresAt(), expiredAt);
            return Outcome.IGNORED;
        }

        return cancelOrderUseCase.cancelUnpaidOrderOnPaymentExpiry(order, Instant.now())
                ? Outcome.CANCELED
                : Outcome.IGNORED;
    }
}
