package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.response.SignInMethodsResponse;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/** Loads the active account behind the authenticated subject for the sign-in method use cases. */
@Component
@RequiredArgsConstructor
class SignInAccountResolver {

    private final UserAccountRepository accounts;

    UserAccountEntity requireActive(String subject) {
        long id;
        try {
            id = Long.parseLong(subject);
        } catch (NumberFormatException ex) {
            throw new InvalidCredentialsException("Invalid authenticated account.");
        }
        UserAccountEntity account =
                accounts.findById(id).orElseThrow(() -> new UserNotFoundException("Account not found."));
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Account is not active.");
        }
        return account;
    }

    static SignInMethodsResponse describe(UserAccountEntity account) {
        return new SignInMethodsResponse(account.hasPassword(), account.getGoogleSubject() != null);
    }
}
