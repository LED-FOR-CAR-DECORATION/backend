package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.request.GoogleLoginRequest;
import com.lumintra.backend.iam.api.response.LoginResponse;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.domain.model.GoogleIdentity;
import com.lumintra.backend.iam.domain.service.LoginAttemptService;
import com.lumintra.backend.iam.domain.service.RefreshTokenService;
import com.lumintra.backend.iam.infrastructure.integration.GoogleIdentityVerifier;
import com.lumintra.backend.iam.infrastructure.persistence.entity.CustomerEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.CustomerRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.iam.AccountLockedException;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException;
import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GoogleLoginUseCase {

    private static final Logger log = LoggerFactory.getLogger(GoogleLoginUseCase.class);
    private final GoogleIdentityVerifier googleIdentityVerifier;
    private final UserAccountRepository userAccountRepository;
    private final CustomerRepository customerRepository;
    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptService loginAttemptService;

    @Transactional
    public LoginResponse execute(GoogleLoginRequest request) {
        GoogleIdentity identity = googleIdentityVerifier.verify(request.idToken())
                .orElseThrow(() -> new InvalidCredentialsException("Failed to verify Google token."));
        if (!identity.emailVerified()) {
            throw new GoogleSignInException(GoogleSignInException.Reason.EMAIL_NOT_VERIFIED);
        }
        String email = identity.email();

        if (loginAttemptService.isAccountLocked(email)) {
            log.warn("Google login rejected: Account locked [email={}]", email);
            throw new AccountLockedException("Account is locked for 15 minutes.");
        }

        UserAccountEntity account = userAccountRepository.findByGoogleSubject(identity.subject())
                .or(() -> userAccountRepository.findByEmail(email))
                .map(existing -> signInToExisting(existing, identity))
                .orElseGet(() -> register(identity));

        loginAttemptService.resetAttempts(email);

        String accessToken = tokenProvider.createAccessToken(account.getAccountId(), account.getEmail(), List.of("ROLE_CUSTOMER"));
        String refreshToken = tokenProvider.createRefreshToken(account.getAccountId());

        refreshTokenService.storeRefreshToken(account.getAccountId(), refreshToken);

        log.info("Google login successful [accountId={}] [accountType={}]", account.getAccountId(), account.getAccountType());

        return LoginResponse.of(accessToken, refreshToken);
    }

    /** Rejects accounts Google may not enter, and links the Google account on first use. */
    private UserAccountEntity signInToExisting(UserAccountEntity account, GoogleIdentity identity) {
        if (account.getAccountType() == AccountType.EMPLOYEE) {
            // The Google token is genuine, so this does not count towards the password lockout.
            throw new InvalidCredentialsException("Google login is not supported for staff accounts.");
        }
        if (account.isAccessDisabled()) {
            throw new InvalidCredentialsException("Account is suspended or deleted.");
        }
        if (account.isGoogleLoginTurnedOff()) {
            throw new GoogleSignInException(GoogleSignInException.Reason.LOGIN_DISABLED);
        }
        if (account.getGoogleSubject() != null && !account.getGoogleSubject().equals(identity.subject())) {
            throw new GoogleSignInException(GoogleSignInException.Reason.ACCOUNT_MISMATCH);
        }

        boolean changed = false;
        if (account.getStatus() == AccountStatus.PENDING_VERIFICATION) {
            account.activateThroughVerifiedEmail();
            refreshTokenService.revokeAllTokensForAccount(account.getAccountId());
            changed = true;
        }
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new InvalidCredentialsException("Account is suspended or deleted.");
        }
        if (account.getGoogleSubject() == null) {
            account.linkGoogle(identity.subject());
            changed = true;
            log.info("Google account linked on sign-in [accountId={}]", account.getAccountId());
        }
        return changed ? userAccountRepository.save(account) : account;
    }

    private UserAccountEntity register(GoogleIdentity identity) {
        UserAccountEntity draft = UserAccountEntity.createOAuthCustomerAccount(identity.email(), identity.pictureUrl());
        draft.linkGoogle(identity.subject());
        UserAccountEntity account = userAccountRepository.save(draft);

        customerRepository.save(CustomerEntity.createOAuthCustomer(account, identity.name(), identity.pictureUrl()));

        log.info("New OAuth customer registered automatically [accountId={}] [email={}]", account.getAccountId(), identity.email());
        return account;
    }
}
