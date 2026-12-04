package com.lumintra.backend.iam.application;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.lumintra.backend.iam.api.request.GoogleLoginRequest;
import com.lumintra.backend.iam.api.response.LoginResponse;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleLoginUseCaseTest {

    private static final String SUBJECT = "google-sub-1";

    @Mock
    private GoogleIdTokenVerifier verifier;

    @Mock
    private UserAccountRepository userAccountRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private JwtTokenProvider tokenProvider;

    @Mock
    private LoginAttemptService loginAttemptService;
    @Mock
    private RefreshTokenService refreshTokenService;


    private GoogleLoginUseCase googleLoginUseCase;

    @BeforeEach
    void setUp() {
        googleLoginUseCase = new GoogleLoginUseCase(new GoogleIdentityVerifier(verifier), userAccountRepository,
                customerRepository, tokenProvider, refreshTokenService, loginAttemptService);
    }

    private GoogleIdToken createMockIdToken(String email, String name, String pictureUrl) {
        GoogleIdToken idToken = mock(GoogleIdToken.class);
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setEmail(email);
        payload.setEmailVerified(true);
        payload.setSubject(SUBJECT);
        if (name != null) {
            payload.set("name", name);
        }
        if (pictureUrl != null) {
            payload.set("picture", pictureUrl);
        }
        when(idToken.getPayload()).thenReturn(payload);
        return idToken;
    }

    @Test
    @DisplayName("UTCID01 [N]: Existing active customer logs in successfully with valid Google token")
    void execute_existingActiveCustomer_returnsLoginResponse() throws Exception {
        String token = "valid-google-id-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String email = "customer@example.com";

        GoogleIdToken idToken = createMockIdToken(email, "Jane Doe", "https://img.com/avatar.png");
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(email)).thenReturn(false);

        UserAccountEntity account = new UserAccountEntity();
        account.setAccountId(100L);
        account.setGoogleSubject(SUBJECT);
        account.setEmail(email);
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.ACTIVE);

        when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(account));
        when(tokenProvider.createAccessToken(100L, email, List.of("ROLE_CUSTOMER"))).thenReturn("access-token-100");
        when(tokenProvider.createRefreshToken(100L)).thenReturn("refresh-token-100");

        LoginResponse response = googleLoginUseCase.execute(request);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("access-token-100");
        assertThat(response.getRefreshToken()).isEqualTo("refresh-token-100");
        assertThat(response.getTokenType()).isEqualTo("Bearer");
        assertThat(response.getExpiresIn()).isEqualTo(900);

        verify(loginAttemptService).resetAttempts(email);
        verify(refreshTokenService).storeRefreshToken(100L, "refresh-token-100");
        verify(userAccountRepository, never()).save(any());
        verify(customerRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTCID02 [N]: New customer logs in & auto-provisions UserAccount and Customer profile")
    void execute_newCustomer_provisionsAccountAndReturnsLoginResponse() throws Exception {
        String token = "new-customer-id-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String email = "newuser@example.com";
        String fullName = "Alice Wonder";
        String avatarUrl = "https://img.com/alice.png";

        GoogleIdToken idToken = createMockIdToken(email, fullName, avatarUrl);
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(email)).thenReturn(false);
        when(userAccountRepository.findByEmail(email)).thenReturn(Optional.empty());

        UserAccountEntity savedAccount = new UserAccountEntity();
        savedAccount.setAccountId(200L);
        savedAccount.setEmail(email);
        savedAccount.setAccountType(AccountType.CUSTOMER);
        savedAccount.setStatus(AccountStatus.ACTIVE);
        savedAccount.setAvatarUrl(avatarUrl);

        when(userAccountRepository.save(any(UserAccountEntity.class))).thenReturn(savedAccount);
        when(tokenProvider.createAccessToken(200L, email, List.of("ROLE_CUSTOMER"))).thenReturn("access-token-200");
        when(tokenProvider.createRefreshToken(200L)).thenReturn("refresh-token-200");

        LoginResponse response = googleLoginUseCase.execute(request);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("access-token-200");
        assertThat(response.getRefreshToken()).isEqualTo("refresh-token-200");

        ArgumentCaptor<UserAccountEntity> accountCaptor = ArgumentCaptor.forClass(UserAccountEntity.class);
        verify(userAccountRepository).save(accountCaptor.capture());
        UserAccountEntity capturedAccount = accountCaptor.getValue();
        assertThat(capturedAccount.getEmail()).isEqualTo(email);
        assertThat(capturedAccount.getAccountType()).isEqualTo(AccountType.CUSTOMER);
        assertThat(capturedAccount.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(capturedAccount.getAvatarUrl()).isEqualTo(avatarUrl);

        ArgumentCaptor<CustomerEntity> customerCaptor = ArgumentCaptor.forClass(CustomerEntity.class);
        verify(customerRepository).save(customerCaptor.capture());
        CustomerEntity capturedCustomer = customerCaptor.getValue();
        assertThat(capturedCustomer.getFullName()).isEqualTo(fullName);
        assertThat(capturedCustomer.getAvatarUrl()).isEqualTo(avatarUrl);
        assertThat(capturedCustomer.getAccount()).isEqualTo(savedAccount);

        verify(refreshTokenService).storeRefreshToken(200L, "refresh-token-200");
        verify(loginAttemptService).resetAttempts(email);
    }

    @Test
    @DisplayName("UTCID03 [N]: Normalizes email with whitespace and uppercase characters")
    void execute_normalizesEmail() throws Exception {
        String token = "mixed-case-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String rawEmail = "  Alice.Smith@Domain.COM  ";
        String expectedNormalized = "alice.smith@domain.com";

        GoogleIdToken idToken = createMockIdToken(rawEmail, "Alice", null);
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(expectedNormalized)).thenReturn(false);

        UserAccountEntity account = new UserAccountEntity();
        account.setAccountId(300L);
        account.setGoogleSubject(SUBJECT);
        account.setEmail(expectedNormalized);
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.ACTIVE);

        when(userAccountRepository.findByEmail(expectedNormalized)).thenReturn(Optional.of(account));
        when(tokenProvider.createAccessToken(300L, expectedNormalized, List.of("ROLE_CUSTOMER"))).thenReturn("tok-300");
        when(tokenProvider.createRefreshToken(300L)).thenReturn("ref-300");

        LoginResponse response = googleLoginUseCase.execute(request);

        assertThat(response).isNotNull();
        verify(userAccountRepository).findByEmail(expectedNormalized);
        verify(tokenProvider).createAccessToken(300L, expectedNormalized, List.of("ROLE_CUSTOMER"));
        verify(refreshTokenService).storeRefreshToken(300L, "ref-300");
        verify(loginAttemptService).resetAttempts(expectedNormalized);
    }

    @Test
    @DisplayName("UTCID04 [A]: Throws InvalidCredentialsException when verifier returns null (invalid/expired token)")
    void execute_verifierReturnsNull_throwsInvalidCredentialsException() throws Exception {
        String token = "invalid-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);

        when(verifier.verify(token)).thenReturn(null);

        assertThatThrownBy(() -> googleLoginUseCase.execute(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Failed to verify Google token.");

        verifyNoInteractions(loginAttemptService, userAccountRepository, customerRepository, tokenProvider);
    }

    @Test
    @DisplayName("UTCID05 [A]: Throws InvalidCredentialsException when verifier throws GeneralSecurityException or IOException")
    void execute_verifierThrowsException_throwsInvalidCredentialsException() throws Exception {
        String token = "corrupt-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);

        when(verifier.verify(token)).thenThrow(new GeneralSecurityException("Signature verification failed"));

        assertThatThrownBy(() -> googleLoginUseCase.execute(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Failed to verify Google token.");

        verifyNoInteractions(loginAttemptService, userAccountRepository, customerRepository, tokenProvider);
    }

    @Test
    @DisplayName("UTCID06 [A]: Throws AccountLockedException when account is currently locked")
    void execute_accountLocked_throwsAccountLockedException() throws Exception {
        String token = "locked-account-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String email = "locked@example.com";

        GoogleIdToken idToken = createMockIdToken(email, "Locked User", null);
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(email)).thenReturn(true);

        assertThatThrownBy(() -> googleLoginUseCase.execute(request))
                .isInstanceOf(AccountLockedException.class)
                .hasMessage("Account is locked for 15 minutes.");

        verify(loginAttemptService, never()).resetAttempts(anyString());
        verifyNoInteractions(userAccountRepository, customerRepository, tokenProvider);
    }

    @Test
    @DisplayName("UTCID07 [A]: Rejects staff/employee account without counting a failed attempt")
    void execute_staffAccount_rejectsAndRegistersFailedAttempt() throws Exception {
        String token = "employee-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String email = "staff@lumintra.com";

        GoogleIdToken idToken = createMockIdToken(email, "Staff Member", null);
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(email)).thenReturn(false);

        UserAccountEntity employeeAccount = new UserAccountEntity();
        employeeAccount.setAccountId(50L);
        employeeAccount.setEmail(email);
        employeeAccount.setAccountType(AccountType.EMPLOYEE);
        employeeAccount.setStatus(AccountStatus.ACTIVE);

        when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(employeeAccount));
        assertThatThrownBy(() -> googleLoginUseCase.execute(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Google login is not supported for staff accounts.");

        verify(loginAttemptService, never()).registerFailedAttempt(anyString());
        verify(loginAttemptService, never()).resetAttempts(anyString());
        verifyNoInteractions(customerRepository, tokenProvider);
    }

    @Test
    @DisplayName("UTCID08 [A]: Rejects inactive/suspended customer account")
    void execute_inactiveAccount_throwsInvalidCredentialsException() throws Exception {
        String token = "suspended-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String email = "suspended@example.com";

        GoogleIdToken idToken = createMockIdToken(email, "Suspended User", null);
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(email)).thenReturn(false);

        UserAccountEntity suspendedAccount = new UserAccountEntity();
        suspendedAccount.setAccountId(60L);
        suspendedAccount.setEmail(email);
        suspendedAccount.setAccountType(AccountType.CUSTOMER);
        suspendedAccount.setStatus(AccountStatus.SUSPENDED);

        when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(suspendedAccount));

        assertThatThrownBy(() -> googleLoginUseCase.execute(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Account is suspended or deleted.");

        verify(loginAttemptService, never()).resetAttempts(anyString());
        verifyNoInteractions(tokenProvider);
    }

    private UserAccountEntity customerAccount(String email, AccountStatus status) {
        UserAccountEntity account = new UserAccountEntity();
        account.setAccountId(70L);
        account.setEmail(email);
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(status);
        account.setPasswordHash("hash");
        return account;
    }

    private UserAccountEntity givenExisting(String token, String email, AccountStatus status) throws Exception {
        GoogleIdToken idToken = createMockIdToken(email, "Mai", null);
        when(verifier.verify(token)).thenReturn(idToken);
        UserAccountEntity account = customerAccount(email, status);
        when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(account));
        return account;
    }

    private void assertRejected(String token, GoogleSignInException.Reason reason) {
        assertThatThrownBy(() -> googleLoginUseCase.execute(new GoogleLoginRequest(token)))
                .isInstanceOfSatisfying(GoogleSignInException.class, ex -> assertThat(ex.getReason()).isEqualTo(reason));
        verifyNoInteractions(tokenProvider);
    }

    @Test
    @DisplayName("UTCID09 [N]: Links Google on first sign-in to a password account and keeps the password")
    void execute_passwordAccount_linksAndKeepsPassword() throws Exception {
        UserAccountEntity account = givenExisting("t", "mai@example.com", AccountStatus.ACTIVE);
        when(userAccountRepository.save(account)).thenReturn(account);

        googleLoginUseCase.execute(new GoogleLoginRequest("t"));

        assertThat(account.getGoogleSubject()).isEqualTo(SUBJECT);
        assertThat(account.getPasswordHash()).isEqualTo("hash");
        verify(refreshTokenService, never()).revokeAllTokensForAccount(70L);
    }

    @Test
    @DisplayName("UTCID11 [N]: Activates an unverified registration and drops its password")
    void execute_pendingAccount_activatesAndClearsPassword() throws Exception {
        UserAccountEntity account = givenExisting("t", "mai@example.com", AccountStatus.PENDING_VERIFICATION);
        when(userAccountRepository.save(account)).thenReturn(account);

        googleLoginUseCase.execute(new GoogleLoginRequest("t"));

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getPasswordHash()).isNull();
        assertThat(account.getGoogleSubject()).isEqualTo(SUBJECT);
        verify(refreshTokenService).revokeAllTokensForAccount(70L);
    }

    @Test
    @DisplayName("UTCID12 [A]: Rejects Google sign-in after the owner unlinked it")
    void execute_unlinkedAccount_rejects() throws Exception {
        UserAccountEntity account = givenExisting("t", "mai@example.com", AccountStatus.ACTIVE);
        account.unlinkGoogle();

        assertRejected("t", GoogleSignInException.Reason.LOGIN_DISABLED);
        assertThat(account.getGoogleSubject()).isNull();
    }

    @Test
    @DisplayName("UTCID13 [A]: Rejects another Google account that has the same email")
    void execute_differentSubject_rejects() throws Exception {
        givenExisting("t", "mai@example.com", AccountStatus.ACTIVE).setGoogleSubject("someone-else");

        assertRejected("t", GoogleSignInException.Reason.ACCOUNT_MISMATCH);
    }

    @Test
    @DisplayName("UTCID14 [A]: Rejects an email Google has not verified")
    void execute_unverifiedEmail_rejects() throws Exception {
        GoogleIdToken idToken = createMockIdToken("mai@example.com", "Mai", null);
        idToken.getPayload().setEmailVerified(false);
        when(verifier.verify("t")).thenReturn(idToken);

        assertRejected("t", GoogleSignInException.Reason.EMAIL_NOT_VERIFIED);
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    @DisplayName("UTCID15 [A]: Reports a Google outage as unavailable, not as bad credentials")
    void execute_googleUnreachable_reportsUnavailable() throws Exception {
        when(verifier.verify("t")).thenThrow(new IOException("timeout"));

        assertRejected("t", GoogleSignInException.Reason.UNAVAILABLE);
    }

    @Test
    @DisplayName("UTCID10 [B]: New customer auto-registration when name and picture are null")
    void execute_newCustomerWithNullNameAndPicture_handlesNullsSafely() throws Exception {
        String token = "minimal-claims-token";
        GoogleLoginRequest request = new GoogleLoginRequest(token);
        String email = "minimal@example.com";

        GoogleIdToken idToken = createMockIdToken(email, null, null);
        when(verifier.verify(token)).thenReturn(idToken);
        when(loginAttemptService.isAccountLocked(email)).thenReturn(false);
        when(userAccountRepository.findByEmail(email)).thenReturn(Optional.empty());

        UserAccountEntity savedAccount = new UserAccountEntity();
        savedAccount.setAccountId(400L);
        savedAccount.setEmail(email);
        savedAccount.setAccountType(AccountType.CUSTOMER);
        savedAccount.setStatus(AccountStatus.ACTIVE);
        savedAccount.setAvatarUrl(null);

        when(userAccountRepository.save(any(UserAccountEntity.class))).thenReturn(savedAccount);
        when(tokenProvider.createAccessToken(400L, email, List.of("ROLE_CUSTOMER"))).thenReturn("access-token-400");
        when(tokenProvider.createRefreshToken(400L)).thenReturn("refresh-token-400");

        LoginResponse response = googleLoginUseCase.execute(request);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("access-token-400");
        verify(refreshTokenService).storeRefreshToken(400L, "refresh-token-400");

        ArgumentCaptor<UserAccountEntity> accountCaptor = ArgumentCaptor.forClass(UserAccountEntity.class);
        verify(userAccountRepository).save(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getAvatarUrl()).isNull();

        ArgumentCaptor<CustomerEntity> customerCaptor = ArgumentCaptor.forClass(CustomerEntity.class);
        verify(customerRepository).save(customerCaptor.capture());
        assertThat(customerCaptor.getValue().getFullName()).isNull();
        assertThat(customerCaptor.getValue().getAvatarUrl()).isNull();
    }
}
