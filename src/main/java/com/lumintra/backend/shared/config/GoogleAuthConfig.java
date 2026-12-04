package com.lumintra.backend.shared.config;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class GoogleAuthConfig {

    @Value("${google.client.id}")
    private String clientId;

    /** Web sign-in uses its own OAuth client; tokens from either client are accepted. */
    @Value("${google.client.web-id:}")
    private String webClientId;

    @Bean
    public GoogleIdTokenVerifier googleIdTokenVerifier() {
        return new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), new GsonFactory())
                .setAudience(acceptedAudiences())
                .build();
    }

    private List<String> acceptedAudiences() {
        List<String> audiences = new ArrayList<>();
        audiences.add(clientId);
        if (webClientId != null && !webClientId.isBlank() && !webClientId.strip().equals(clientId)) {
            audiences.add(webClientId.strip());
        }
        return audiences;
    }
}