package com.lumintra.backend.shared.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebSocketAllowedOriginsTest {

    @Test
    @DisplayName("UTCID01 [N]: the handshake accepts the deployed site's exact origins as well as the patterns")
    void mergesExactOriginsAndPatterns() {
        // application-dev.properties
        String[] allowed = WebSocketConfig.resolveAllowedOriginPatterns(
                "https://www.lumintra.shop,https://lumintra.shop", "http://localhost:*");

        assertThat(allowed).containsExactly("https://www.lumintra.shop", "https://lumintra.shop", "http://localhost:*");
    }

    @Test
    @DisplayName("UTCID02 [B]: blanks, spaces and duplicates are dropped")
    void trimsAndDeduplicates() {
        assertThat(WebSocketConfig.resolveAllowedOriginPatterns(" https://a.test , ,https://a.test", "  "))
                .containsExactly("https://a.test");
    }

    @Test
    @DisplayName("UTCID03 [B]: nothing configured keeps allowing any origin, as before")
    void nothingConfigured_allowsAny() {
        assertThat(WebSocketConfig.resolveAllowedOriginPatterns(null, null)).containsExactly("*");
        assertThat(WebSocketConfig.resolveAllowedOriginPatterns("", "")).containsExactly("*");
    }
}
