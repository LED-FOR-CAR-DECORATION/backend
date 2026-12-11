package com.lumintra.backend.payment;

import com.lumintra.backend.commerce.application.CancelOrderUseCase;
import com.lumintra.backend.commerce.application.listener.OrderPaymentExpiredEventListener;
import com.lumintra.backend.commerce.application.service.OrderPaymentExpiryHandler;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.domain.service.LedInstanceFulfillmentPort;
import com.lumintra.backend.commerce.domain.service.OrderPaymentLookupService;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.mapper.OrderMapper;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commission.application.listener.CommissionPaymentExpiredEventListener;
import com.lumintra.backend.commission.application.service.CommissionPaymentExpiryHandler;
import com.lumintra.backend.commission.application.service.RevisionCheckoutReverter;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.device.domain.service.LedInventoryService;
import com.lumintra.backend.payment.application.ExpirePaymentsScheduler;
import com.lumintra.backend.payment.domain.model.PaymentSessionMetadata;
import com.lumintra.backend.payment.domain.model.PaymentStatus;
import com.lumintra.backend.payment.domain.model.PaymentTargetType;
import com.lumintra.backend.payment.domain.service.PaymentSessionMetadataStore;
import com.lumintra.backend.payment.infrastructure.persistence.entity.PaymentTransactionEntity;
import com.lumintra.backend.payment.infrastructure.persistence.repository.PaymentTransactionRepository;
import com.lumintra.backend.store.domain.service.BundleLookupService;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

/**
 * End-to-end expiry propagation through the real Spring wiring: ExpirePaymentsScheduler commits the EXPIRED payment,
 * publishes PaymentExpiredEvent, and the AFTER_COMMIT listeners move the order / commission on in their own
 * transactions. Runs outside a test transaction so AFTER_COMMIT listeners actually fire.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:payment_expiry_propagation_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
        ExpirePaymentsScheduler.class,
        CommissionPaymentExpiredEventListener.class,
        CommissionPaymentExpiryHandler.class,
        OrderPaymentExpiredEventListener.class,
        OrderPaymentExpiryHandler.class,
        CancelOrderUseCase.class
})
class PaymentExpiryPropagationIntegrationTest {

    @Autowired private ExpirePaymentsScheduler scheduler;
    @Autowired private PaymentTransactionRepository payments;
    @Autowired private OrderRepository orders;
    @Autowired private CommissionRequestRepository commissions;

    @MockitoBean private PaymentSessionMetadataStore metadataStore;
    @MockitoBean private OrderPaymentLookupService orderPaymentLookupService;
    @MockitoBean private RevisionCheckoutReverter revisionCheckoutReverter;
    @MockitoBean private ProductLookupService productLookupService;
    @MockitoBean private BundleLookupService bundleLookupService;
    @MockitoBean private LedInventoryService ledInventoryService;
    @MockitoBean private LedInstanceFulfillmentPort ledInstanceFulfillmentPort;
    @MockitoBean private OrderMapper orderMapper;

    private final Instant past = Instant.now().minus(Duration.ofMinutes(5));

    @AfterEach
    void cleanUp() {
        payments.deleteAll();
        orders.deleteAll();
        commissions.deleteAll();
    }

    @Test
    @DisplayName("[N]: an expired order payment cancels its PENDING_PAYMENT order")
    void expiredOrderPayment_cancelsPendingOrder() {
        OrderEntity order = orders.save(order(OrderStatus.PENDING_PAYMENT));
        pendingPayment(PaymentTargetType.ORDER, order.getOrderId(), "LMTORD" + order.getOrderId() + "AB12CD34");

        assertThat(scheduler.expirePendingPaymentsAt(Instant.now())).isEqualTo(1);

        assertThat(orders.findById(order.getOrderId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.CANCELED);
    }

    @Test
    @DisplayName("[N]: an expired initial commission payment moves PENDING_PAYMENT to EXPIRED")
    void expiredCommissionPayment_expiresQuote() {
        String code = "LMTCMS" + System.nanoTime();
        CommissionRequestEntity commission = commissions.save(commission(CommissionStatus.PENDING_PAYMENT, code));
        pendingPayment(PaymentTargetType.COMMISSION_INITIAL, commission.getCommissionId(), code);

        assertThat(scheduler.expirePendingPaymentsAt(Instant.now())).isEqualTo(1);

        CommissionRequestEntity reloaded = commissions.findById(commission.getCommissionId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(CommissionStatus.EXPIRED);
        assertThat(reloaded.getActivePaymentCode()).isNull();
    }

    @Test
    @DisplayName("[B]: paid / cancelled targets are never overwritten, and a second run changes nothing")
    void alreadySettledTargets_untouched_andRerunIsIdempotent() {
        OrderEntity paidOrder = orders.save(order(OrderStatus.PROCESSING));
        pendingPayment(PaymentTargetType.ORDER, paidOrder.getOrderId(), "LMTORD" + paidOrder.getOrderId() + "PAID0001");
        String code = "LMTCMS" + System.nanoTime();
        CommissionRequestEntity paidCommission = commissions.save(commission(CommissionStatus.PAID, code));
        pendingPayment(PaymentTargetType.COMMISSION_INITIAL, paidCommission.getCommissionId(), code);
        OrderEntity cancelledOrder = orders.save(order(OrderStatus.CANCELED));
        pendingPayment(PaymentTargetType.ORDER, cancelledOrder.getOrderId(), "LMTORD" + cancelledOrder.getOrderId() + "CNCL0001");

        assertThat(scheduler.expirePendingPaymentsAt(Instant.now())).isEqualTo(3);
        assertThat(scheduler.expirePendingPaymentsAt(Instant.now())).isZero();

        assertThat(orders.findById(paidOrder.getOrderId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PROCESSING);
        assertThat(orders.findById(cancelledOrder.getOrderId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.CANCELED);
        assertThat(commissions.findById(paidCommission.getCommissionId()).orElseThrow().getStatus())
                .isEqualTo(CommissionStatus.PAID);
        assertThat(payments.findAll()).allMatch(p -> p.getPaymentStatus() == PaymentStatus.EXPIRED);
    }

    private OrderEntity order(OrderStatus status) {
        return OrderEntity.of(null, 42L, null, new BigDecimal("100000.00"), BigDecimal.ZERO,
                new BigDecimal("100000.00"), OrderType.DIGITAL, status, past);
    }

    private CommissionRequestEntity commission(CommissionStatus status, String activeCode) {
        return CommissionRequestEntity.builder()
                .customerId(501L).title("Expiry test").tierCode("BASIC")
                .status(status).activePaymentCode(activeCode)
                .quoteExpiresAt(past)
                .initialPrice(new BigDecimal("350000.00")).totalPrice(new BigDecimal("350000.00"))
                .build();
    }

    private void pendingPayment(PaymentTargetType type, Long targetId, String code) {
        payments.save(PaymentTransactionEntity.createPending(
                targetId, PaymentTransactionEntity.GATEWAY_SEPAY, code, new BigDecimal("100000.00")));
        given(metadataStore.findByPaymentCode(code))
                .willReturn(Optional.of(new PaymentSessionMetadata(code, type, targetId, 42L, past)));
    }
}
