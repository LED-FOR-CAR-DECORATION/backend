package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.response.SignInMethodsResponse;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Turns Google sign-in off. A password must exist so the account stays reachable. */
@Service
@RequiredArgsConstructor
public class UnlinkGoogleAccountUseCase {

    private static final Logger log = LoggerFactory.getLogger(UnlinkGoogleAccountUseCase.class);

    private final SignInAccountResolver accountResolver;
    private final UserAccountRepository userAccountRepository;

    @Transactional
    public SignInMethodsResponse execute(String subject) {
        UserAccountEntity account = accountResolver.requireActive(subject);
        if (!account.hasPassword()) {
            throw new GoogleSignInException(GoogleSignInException.Reason.PASSWORD_REQUIRED);
        }
        account.unlinkGoogle();
        userAccountRepository.save(account);
        log.info("Google account unlinked [accountId={}]", account.getAccountId());
        return SignInAccountResolver.describe(account);
    }
}
