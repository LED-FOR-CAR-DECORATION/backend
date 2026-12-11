package com.lumintra.backend.commerce;

import com.lumintra.backend.commerce.application.CancelOrderUseCase;
import com.lumintra.backend.commerce.application.listener.OrderPaymentExpiredEventListener;
import com.lumintra.backend.commerce.application.service.OrderPaymentExpiryHandler;
import com.lumintra.backend.commerce.application.service.OrderPaymentExpiryHandler.Outcome;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.payment.domain.event.PaymentExpiredEvent;
import com.lumintra.backend.payment.domain.model.PaymentTargetType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderPaymentExpiryHandlerTest {

    private static final long ORDER_ID = 301L;
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private final OrderRepository orders = mock(OrderRepository.class);
    private final CancelOrderUseCase cancelOrder = mock(CancelOrderUseCase.class);
    private final OrderPaymentExpiryHandler handler = new OrderPaymentExpiryHandler(orders, cancelOrder);

    private OrderEntity order(OrderStatus status, Instant expiresAt) {
        OrderEntity order = OrderEntity.of(ORDER_ID, 42L, null, new BigDecimal("100000.00"), BigDecimal.ZERO,
                new BigDecimal("100000.00"), OrderType.PHYSICAL, status, expiresAt);
        when(orders.findById(ORDER_ID)).thenReturn(Optional.of(order));
        return order;
    }

    private static PaymentExpiredEvent expired(PaymentTargetType type, Long targetId) {
        return new PaymentExpiredEvent(9L, "LMTORD301AB12CD34", type, targetId, NOW);
    }

    @Test
    @DisplayName("[N]: expired payment of a PENDING_PAYMENT order whose window closed -> order cancelled")
    void pendingOrder_windowClosed_isCancelled() {
        OrderEntity order = order(OrderStatus.PENDING_PAYMENT, NOW.minus(Duration.ofMinutes(1)));
        when(cancelOrder.cancelUnpaidOrderOnPaymentExpiry(eq(order), any(Instant.class))).thenReturn(true);

        assertThat(handler.handle(expired(PaymentTargetType.ORDER, ORDER_ID))).isEqualTo(Outcome.CANCELED);

        verify(cancelOrder).cancelUnpaidOrderOnPaymentExpiry(eq(order), any(Instant.class));
    }

    @Test
    @DisplayName("[B]: concurrent update between read and cancel -> IGNORED")
    void pendingOrder_lostRace_isIgnored() {
        OrderEntity order = order(OrderStatus.PENDING_PAYMENT, NOW.minus(Duration.ofMinutes(1)));
        when(cancelOrder.cancelUnpaidOrderOnPaymentExpiry(eq(order), any(Instant.class))).thenReturn(false);

        assertThat(handler.handle(expired(PaymentTargetType.ORDER, ORDER_ID))).isEqualTo(Outcome.IGNORED);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "PENDING_PAYMENT", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("[B]: paid, cancelled or otherwise advanced orders are never overwritten (idempotent replay)")
    void nonPendingOrder_isIgnored(OrderStatus status) {
        order(status, NOW.minus(Duration.ofMinutes(1)));

        assertThat(handler.handle(expired(PaymentTargetType.ORDER, ORDER_ID))).isEqualTo(Outcome.IGNORED);

        verifyNoInteractions(cancelOrder);
    }

    @Test
    @DisplayName("[B]: order payment window still open -> IGNORED")
    void pendingOrder_windowStillOpen_isIgnored() {
        order(OrderStatus.PENDING_PAYMENT, NOW.plus(Duration.ofMinutes(5)));

        assertThat(handler.handle(expired(PaymentTargetType.ORDER, ORDER_ID))).isEqualTo(Outcome.IGNORED);

        verifyNoInteractions(cancelOrder);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentTargetType.class, names = "ORDER", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("[A]: commission payments are not order payments")
    void commissionPayment_isIgnored(PaymentTargetType type) {
        assertThat(handler.handle(expired(type, ORDER_ID))).isEqualTo(Outcome.IGNORED);

        verifyNoInteractions(orders, cancelOrder);
    }

    @Test
    @DisplayName("[A]: missing order id or unknown order -> IGNORED")
    void missingOrUnknownOrder_isIgnored() {
        when(orders.findById(ORDER_ID)).thenReturn(Optional.empty());

        assertThat(handler.handle(expired(PaymentTargetType.ORDER, null))).isEqualTo(Outcome.IGNORED);
        assertThat(handler.handle(expired(PaymentTargetType.ORDER, ORDER_ID))).isEqualTo(Outcome.IGNORED);

        verify(cancelOrder, never()).cancelUnpaidOrderOnPaymentExpiry(any(), any());
    }

    @Test
    @DisplayName("[A]: listener delegates to the handler and never throws back into the expiry batch")
    void listener_swallowsHandlerFailure() {
        OrderPaymentExpiryHandler failing = mock(OrderPaymentExpiryHandler.class);
        OrderPaymentExpiredEventListener listener = new OrderPaymentExpiredEventListener(failing);
        PaymentExpiredEvent event = expired(PaymentTargetType.ORDER, ORDER_ID);
        when(failing.handle(event)).thenThrow(new IllegalStateException("db down"));

        assertThatCode(() -> listener.onPaymentExpired(event)).doesNotThrowAnyException();

        verify(failing).handle(event);
    }
}
