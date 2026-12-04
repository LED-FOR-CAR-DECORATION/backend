package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.request.GoogleLoginRequest;
import com.lumintra.backend.iam.api.response.SignInMethodsResponse;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.domain.model.GoogleIdentity;
import com.lumintra.backend.iam.infrastructure.integration.GoogleIdentityVerifier;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException;
import com.lumintra.backend.shared.exception.iam.GoogleSignInException.Reason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleAccountLinkUseCaseTest {

    private static final GoogleLoginRequest REQUEST = new GoogleLoginRequest("token");

    @Mock
    private UserAccountRepository accounts;

    @Mock
    private GoogleIdentityVerifier google;

    private UserAccountEntity account;
    private GetSignInMethodsUseCase methods;
    private LinkGoogleAccountUseCase link;
    private UnlinkGoogleAccountUseCase unlink;

    @BeforeEach
    void setUp() {
        SignInAccountResolver resolver = new SignInAccountResolver(accounts);
        methods = new GetSignInMethodsUseCase(resolver);
        link = new LinkGoogleAccountUseCase(resolver, google, accounts);
        unlink = new UnlinkGoogleAccountUseCase(resolver, accounts);
        account = new UserAccountEntity();
        account.setAccountId(5L);
        account.setEmail("mai@example.com");
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.ACTIVE);
        account.setPasswordHash("hash");
    }

    private void givenAccount() {
        when(accounts.findById(5L)).thenReturn(Optional.of(account));
    }

    private void givenGoogle(String email, boolean verified) {
        when(google.verify("token")).thenReturn(Optional.of(new GoogleIdentity("sub", email, verified, null, null)));
    }

    private void assertLinkRejected(Reason reason) {
        assertThatThrownBy(() -> link.execute("5", REQUEST))
                .isInstanceOfSatisfying(GoogleSignInException.class, ex -> assertThat(ex.getReason()).isEqualTo(reason));
        verify(accounts, never()).save(any());
    }

    @Test
    void linksTheGoogleAccountWithTheSameEmail() {
        givenAccount();
        givenGoogle("mai@example.com", true);

        assertThat(link.execute("5", REQUEST)).isEqualTo(new SignInMethodsResponse(true, true));
        assertThat(account.getGoogleSubject()).isEqualTo("sub");
        verify(accounts).save(account);
    }

    @Test
    void linkingAgainTurnsGoogleSignInBackOn() {
        account.unlinkGoogle();
        givenAccount();
        givenGoogle("mai@example.com", true);

        link.execute("5", REQUEST);

        assertThat(account.isGoogleLoginTurnedOff()).isFalse();
    }

    @Test
    void rejectsAnotherEmail() {
        givenAccount();
        givenGoogle("other@example.com", true);

        assertLinkRejected(Reason.EMAIL_MISMATCH);
    }

    @Test
    void rejectsAnUnverifiedEmail() {
        givenAccount();
        givenGoogle("mai@example.com", false);

        assertLinkRejected(Reason.EMAIL_NOT_VERIFIED);
    }

    @Test
    void rejectsAnInvalidTokenWithoutUsing401() {
        givenAccount();
        when(google.verify("token")).thenReturn(Optional.empty());

        assertLinkRejected(Reason.INVALID_TOKEN);
        assertThat(new GoogleSignInException(Reason.INVALID_TOKEN).getStatus().value()).isEqualTo(400);
    }

    @Test
    void rejectsAGoogleAccountOwnedByAnotherAccount() {
        givenAccount();
        givenGoogle("mai@example.com", true);
        UserAccountEntity other = new UserAccountEntity();
        other.setAccountId(9L);
        when(accounts.findByGoogleSubject("sub")).thenReturn(Optional.of(other));

        assertLinkRejected(Reason.ALREADY_LINKED);
    }

    @Test
    void rejectsStaff() {
        account.setAccountType(AccountType.EMPLOYEE);
        givenAccount();

        assertLinkRejected(Reason.CUSTOMERS_ONLY);
    }

    @Test
    void unlinkNeedsAPassword() {
        account.setPasswordHash(null);
        account.setGoogleSubject("sub");
        givenAccount();

        assertThatThrownBy(() -> unlink.execute("5"))
                .isInstanceOfSatisfying(
                        GoogleSignInException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo(Reason.PASSWORD_REQUIRED));
        assertThat(account.getGoogleSubject()).isEqualTo("sub");
    }

    @Test
    void unlinkRemovesTheLinkAndTurnsGoogleSignInOff() {
        account.setGoogleSubject("sub");
        givenAccount();

        assertThat(unlink.execute("5")).isEqualTo(new SignInMethodsResponse(true, false));
        assertThat(account.isGoogleLoginTurnedOff()).isTrue();
    }

    @Test
    void describesAGoogleOnlyAccount() {
        account.setPasswordHash(null);
        account.setGoogleSubject("sub");
        givenAccount();

        assertThat(methods.execute("5")).isEqualTo(new SignInMethodsResponse(false, true));
    }

    @Test
    void rejectsAnInactiveAccount() {
        account.setStatus(AccountStatus.SUSPENDED);
        givenAccount();

        assertThatThrownBy(() -> methods.execute("5")).isInstanceOf(AccessDeniedException.class);
    }
}
