package com.lumintra.backend.commerce.domain.model;

/** What kinds of items a bundle contains, used to decide its cart quantity limit and shipping. */
public record BundleComposition(boolean containsCharacter, boolean containsLed) {

    public static final BundleComposition EMPTY = new BundleComposition(false, false);
}
