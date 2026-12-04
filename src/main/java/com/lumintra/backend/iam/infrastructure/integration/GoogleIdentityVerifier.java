package com.lumintra.backend.iam.infrastructure.integration;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.lumintra.backend.iam.domain.model.GoogleIdentity;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Locale;
import java.util.Optional;

/** Keeps the Google SDK out of the use cases. */
@Component
@RequiredArgsConstructor
public class GoogleIdentityVerifier {

    private static final Logger log = LoggerFactory.getLogger(GoogleIdentityVerifier.class);

    private final GoogleIdTokenVerifier verifier;

    /**
     * @return empty when the token is invalid, expired or issued for another client
     * @throws GoogleSignInException when Google cannot be reached to check the signature
     */
    public Optional<GoogleIdentity> verify(String rawIdToken) {
        try {
            GoogleIdToken token = verifier.verify(rawIdToken);
            if (token == null) {
                return Optional.empty();
            }
            GoogleIdToken.Payload payload = token.getPayload();
            return Optional.of(new GoogleIdentity(
                    payload.getSubject(),
                    payload.getEmail().trim().toLowerCase(Locale.ROOT),
                    Boolean.TRUE.equals(payload.getEmailVerified()),
                    (String) payload.get("name"),
                    (String) payload.get("picture")));
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            log.warn("Google token rejected", ex);
            return Optional.empty();
        } catch (IOException ex) {
            log.error("Google token verification unavailable", ex);
            throw new GoogleSignInException(GoogleSignInException.Reason.UNAVAILABLE, ex);
        }
    }
}
