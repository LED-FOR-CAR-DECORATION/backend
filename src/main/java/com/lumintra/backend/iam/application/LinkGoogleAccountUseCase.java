package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.request.GoogleLoginRequest;
import com.lumintra.backend.iam.api.response.SignInMethodsResponse;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.domain.model.GoogleIdentity;
import com.lumintra.backend.iam.infrastructure.integration.GoogleIdentityVerifier;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException.Reason;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Links the Google account that has the same email as the signed-in customer. */
@Service
@RequiredArgsConstructor
public class LinkGoogleAccountUseCase {

    private static final Logger log = LoggerFactory.getLogger(LinkGoogleAccountUseCase.class);

    private final SignInAccountResolver accountResolver;
    private final GoogleIdentityVerifier googleIdentityVerifier;
    private final UserAccountRepository userAccountRepository;

    @Transactional
    public SignInMethodsResponse execute(String subject, GoogleLoginRequest request) {
        UserAccountEntity account = accountResolver.requireActive(subject);
        if (account.getAccountType() != AccountType.CUSTOMER) {
            throw new GoogleSignInException(Reason.CUSTOMERS_ONLY);
        }
        // Failures here must not be 401: the caller is authenticated and would be signed out by the client.
        GoogleIdentity identity = googleIdentityVerifier.verify(request.idToken())
                .orElseThrow(() -> new GoogleSignInException(Reason.INVALID_TOKEN));
        if (!identity.emailVerified()) {
            throw new GoogleSignInException(Reason.EMAIL_NOT_VERIFIED);
        }
        if (!identity.email().equalsIgnoreCase(account.getEmail())) {
            throw new GoogleSignInException(Reason.EMAIL_MISMATCH);
        }
        userAccountRepository.findByGoogleSubject(identity.subject())
                .filter(other -> !other.getAccountId().equals(account.getAccountId()))
                .ifPresent(other -> {
                    throw new GoogleSignInException(Reason.ALREADY_LINKED);
                });

        account.linkGoogle(identity.subject());
        userAccountRepository.save(account);
        log.info("Google account linked [accountId={}]", account.getAccountId());
        return SignInAccountResolver.describe(account);
    }
}
