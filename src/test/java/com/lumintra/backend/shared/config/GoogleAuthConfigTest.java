package com.lumintra.backend.shared.config;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleAuthConfigTest {

    @Test
    @DisplayName("UTCID01 [N]: googleIdTokenVerifier returns configured GoogleIdTokenVerifier bean")
    void googleIdTokenVerifier_createsConfiguredVerifier() {
        GoogleAuthConfig config = new GoogleAuthConfig();
        ReflectionTestUtils.setField(config, "clientId", "sample-google-client-id.apps.googleusercontent.com");

        GoogleIdTokenVerifier verifier = config.googleIdTokenVerifier();

        assertThat(verifier).isNotNull();
        assertThat(verifier.getAudience()).contains("sample-google-client-id.apps.googleusercontent.com");
    }

    @Test
    @DisplayName("UTCID02 [B]: googleIdTokenVerifier handles empty clientId string")
    void googleIdTokenVerifier_handlesEmptyClientId() {
        GoogleAuthConfig config = new GoogleAuthConfig();
        ReflectionTestUtils.setField(config, "clientId", "");

        GoogleIdTokenVerifier verifier = config.googleIdTokenVerifier();

        assertThat(verifier).isNotNull();
        assertThat(verifier.getAudience()).contains("");
    }

    @Test
    @DisplayName("UTCID03 [N]: accepts tokens from both the primary and the web client")
    void googleIdTokenVerifier_acceptsPrimaryAndWebClient() {
        assertThat(audienceFor("app-client", " web-client ")).containsExactly("app-client", "web-client");
    }

    @Test
    @DisplayName("UTCID04 [B]: ignores a missing or blank web client id")
    void googleIdTokenVerifier_ignoresBlankWebClient() {
        assertThat(audienceFor("app-client", null)).containsExactly("app-client");
        assertThat(audienceFor("app-client", "   ")).containsExactly("app-client");
    }

    @Test
    @DisplayName("UTCID05 [B]: does not repeat the client id when both are equal")
    void googleIdTokenVerifier_doesNotRepeatSameClient() {
        assertThat(audienceFor("same-client", "same-client")).containsExactly("same-client");
    }

    private static java.util.Collection<String> audienceFor(String clientId, String webClientId) {
        GoogleAuthConfig config = new GoogleAuthConfig();
        ReflectionTestUtils.setField(config, "clientId", clientId);
        ReflectionTestUtils.setField(config, "webClientId", webClientId);
        return config.googleIdTokenVerifier().getAudience();
    }
}
