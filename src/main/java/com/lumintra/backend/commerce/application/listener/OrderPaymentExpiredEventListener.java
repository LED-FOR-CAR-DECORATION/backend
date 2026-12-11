package com.lumintra.backend.commerce.application.listener;

import com.lumintra.backend.commerce.application.service.OrderPaymentExpiryHandler;
import com.lumintra.backend.payment.domain.event.PaymentExpiredEvent;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reacts to {@link PaymentExpiredEvent} for order payments: cancels the unpaid order.
 *
 * <p>Runs after {@code ExpirePaymentsScheduler}'s transaction commits, so the order only changes once the payment
 * is definitely EXPIRED. Each event is applied in its own transaction ({@link OrderPaymentExpiryHandler}); failures
 * are logged and swallowed so the remaining events of the batch are still handled.
 */
@Component
@RequiredArgsConstructor
public class OrderPaymentExpiredEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentExpiredEventListener.class);

    private final OrderPaymentExpiryHandler handler;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentExpired(PaymentExpiredEvent event) {
        try {
            handler.handle(event);
        } catch (RuntimeException ex) {
            log.error("Order payment expiry failed; order left unchanged [targetType={}] [orderId={}]"
                            + " [paymentCode={}] [reason={}]",
                    event.targetType(), event.targetId(), event.paymentCode(), ex.getMessage(), ex);
        }
    }
}
