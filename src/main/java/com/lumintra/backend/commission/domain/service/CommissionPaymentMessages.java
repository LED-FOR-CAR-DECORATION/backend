package com.lumintra.backend.commission.domain.service;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Wording of the SYSTEM chat message posted when a commission is paid.
 * A commission is paid in full once, so the text never calls it a deposit.
 */
public final class CommissionPaymentMessages {

    private static final String UNLOCKED = "Quy trình thiết kế và phòng trò chuyện đã được mở.";

    private CommissionPaymentMessages() {
    }

    /**
     * @param amount amount paid in VND, or {@code null} when the payment event carries none
     * @return e.g. "Đã thanh toán thành công 11.500 VND. Quy trình thiết kế và phòng trò chuyện đã được mở."
     */
    public static String paymentConfirmed(BigDecimal amount) {
        if (amount == null) {
            return "Đã thanh toán thành công. " + UNLOCKED;
        }
        return "Đã thanh toán thành công " + formatVnd(amount) + ". " + UNLOCKED;
    }

    /** Vietnamese grouping: "." between thousands, "," before decimals, e.g. "1.250.000,5 VND". */
    static String formatVnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.##", symbols).format(amount) + " VND";
    }
}
