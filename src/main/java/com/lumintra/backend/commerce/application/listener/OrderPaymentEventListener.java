package com.lumintra.backend.commerce.application.listener;

import com.lumintra.backend.commerce.application.service.OrderFulfillmentService;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.payment.domain.event.PaymentSucceededEvent;
import com.lumintra.backend.payment.domain.model.PaymentTargetType;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;

/**
 * Listener for PaymentSucceededEvent to transition paid Commerce orders and provision
 * any digital entitlements (characters, subscriptions, bundle contents).
 */
@Component
@RequiredArgsConstructor
public class OrderPaymentEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentEventListener.class);

    private final OrderRepository orderRepository;
    private final OrderFulfillmentService orderFulfillmentService;

    @EventListener
    @Transactional
    public void onPaymentSucceeded(PaymentSucceededEvent event) {
        if (event == null) {
            return;
        }

        if (event.targetType() != PaymentTargetType.ORDER) {
            log.debug("PaymentSucceededEvent ignored: targetType is {} [paymentId={}] [targetId={}]",
                    event.targetType(), event.paymentId(), event.targetId());
            return;
        }

        Long orderId = event.targetId();
        if (orderId == null) {
            log.warn("PaymentSucceededEvent ignored: targetId is null [paymentId={}]", event.paymentId());
            return;
        }

        Optional<OrderEntity> orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty()) {
            log.warn("Order not found for PaymentSucceededEvent [orderId={}] [paymentId={}]", orderId, event.paymentId());
            return;
        }

        OrderEntity order = orderOpt.get();
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.info("Order payment transition skipped: order is in non-pending status {} [orderId={}] [paymentId={}]",
                    order.getStatus(), orderId, event.paymentId());
            return;
        }

        if (orderFulfillmentService.completeSettledOrder(order).isEmpty()) {
            log.warn("Order payment transition skipped: concurrent update detected [orderId={}] [paymentId={}]",
                    orderId, event.paymentId());
        }
    }
}
