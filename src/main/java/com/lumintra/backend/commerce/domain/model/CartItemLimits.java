package com.lumintra.backend.commerce.domain.model;

/**
 * Purchase limits of one cart line.
 *
 * @param maxQuantity      highest allowed quantity; {@code null} when only stock limits it
 * @param requiresShipping whether the line ships physical hardware
 */
public record CartItemLimits(Integer maxQuantity, boolean requiresShipping) {

    public static final CartItemLimits SINGLE_DIGITAL = new CartItemLimits(1, false);
    public static final CartItemLimits UNLIMITED_DIGITAL = new CartItemLimits(null, false);
    public static final CartItemLimits HARDWARE = new CartItemLimits(null, true);
}
