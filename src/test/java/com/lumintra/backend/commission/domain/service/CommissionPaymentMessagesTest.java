package com.lumintra.backend.commission.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CommissionPaymentMessagesTest {

    @Test
    @DisplayName("UTCID01 [N]: Amount is shown with Vietnamese thousand separators and no deposit wording")
    void paymentConfirmed_WithAmount_FormatsVndAndOmitsDepositWording() {
        String message = CommissionPaymentMessages.paymentConfirmed(new BigDecimal("11500.00"));

        assertThat(message).isEqualTo(
                "Đã thanh toán thành công 11.500 VND. Quy trình thiết kế và phòng trò chuyện đã được mở.");
        assertThat(message).doesNotContain("cọc");
    }

    @Test
    @DisplayName("UTCID02 [B]: Null amount falls back to the message without an amount")
    void paymentConfirmed_WithNullAmount_UsesFallbackText() {
        assertThat(CommissionPaymentMessages.paymentConfirmed(null)).isEqualTo(
                "Đã thanh toán thành công. Quy trình thiết kế và phòng trò chuyện đã được mở.");
    }

    @Test
    @DisplayName("UTCID03 [B]: Large, fractional and zero amounts keep the VND format")
    void formatVnd_WithBoundaryAmounts_UsesDotGroupingAndCommaDecimals() {
        assertThat(CommissionPaymentMessages.formatVnd(new BigDecimal("1250000"))).isEqualTo("1.250.000 VND");
        assertThat(CommissionPaymentMessages.formatVnd(new BigDecimal("999.5"))).isEqualTo("999,5 VND");
        assertThat(CommissionPaymentMessages.formatVnd(BigDecimal.ZERO)).isEqualTo("0 VND");
    }
}
