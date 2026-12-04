package com.lumintra.backend.iam;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.jayway.jsonpath.JsonPath;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.service.PasswordResetOtpStore;
import com.lumintra.backend.iam.infrastructure.persistence.entity.CustomerEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.CustomerRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boots the whole application on H2 and drives password sign-in, Google sign-in and account linking over HTTP.
 * Only Google's token verification and the password reset OTP store are replaced.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:google_link_it;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "app.redis.enabled=false",
        "spring.cache.type=simple",
        "JWT_SECRET=test-secret-key-that-is-at-least-32-bytes-long-for-hmac",
        "GOOGLE_CLIENT_ID=test-google-client-id",
        "RESEND_API_KEY=re_test_key",
        "ADMIN_EMAIL=admin@lumintra.test",
        "ADMIN_PASSWORD=Password123!",
        "TEST_CUSTOMER_EMAIL=customer@lumintra.test",
        "TEST_CUSTOMER_PASSWORD=Password123!",
        "TEST_MANAGER_EMAIL=manager@lumintra.test",
        "TEST_MANAGER_PASSWORD=Password123!",
        "TEST_STAFF_EMAIL=staff@lumintra.test",
        "TEST_STAFF_PASSWORD=Password123!",
        "TEST_DESIGNER_EMAIL=designer@lumintra.test",
        "TEST_DESIGNER_PASSWORD=Password123!"
})
@AutoConfigureMockMvc
class GoogleAccountLinkingIntegrationTest {

    private static final String PASSWORD = "Password123!";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private GoogleIdTokenVerifier google;

    @MockitoBean
    private PasswordResetOtpStore otpStore;

    private String googleToken(String email) throws Exception {
        String raw = "google-token-" + email;
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setEmail(email);
        payload.setEmailVerified(true);
        payload.setSubject("sub-" + email);
        GoogleIdToken token = mock(GoogleIdToken.class);
        when(token.getPayload()).thenReturn(payload);
        when(google.verify(raw)).thenReturn(token);
        return raw;
    }

    private UserAccountEntity register(String email, AccountStatus state) {
        UserAccountEntity account = UserAccountEntity.createCustomerAccount(email, passwordEncoder.encode(PASSWORD));
        account.setStatus(state);
        account = accounts.save(account);
        customers.save(CustomerEntity.createCustomerFor(account));
        return account;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions passwordLogin(String email, String password) throws Exception {
        return send(post("/api/auth/login"), "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
    }

    private ResultActions googleLogin(String idToken) throws Exception {
        return send(post("/api/auth/google"), "{\"idToken\":\"%s\"}".formatted(idToken));
    }

    private static String bearer(ResultActions login) throws Exception {
        String json = login.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(json, "$.data.accessToken");
    }

    private ResultActions methods(String bearer) throws Exception {
        return mvc.perform(get("/api/users/me/sign-in-methods").header("Authorization", bearer));
    }

    @Test
    @DisplayName("Password account: Google links on first use, unlink blocks Google, linking again restores it")
    void passwordAccountLinkUnlinkRelink() throws Exception {
        String email = "mai@example.com";
        register(email, AccountStatus.ACTIVE);
        String idToken = googleToken(email);

        String session = bearer(passwordLogin(email, PASSWORD));
        methods(session).andExpect(jsonPath("$.data.hasPassword").value(true))
                .andExpect(jsonPath("$.data.googleLinked").value(false));

        googleLogin(idToken).andExpect(status().isOk());
        methods(session).andExpect(jsonPath("$.data.googleLinked").value(true));
        passwordLogin(email, PASSWORD).andExpect(status().isOk());

        mvc.perform(delete("/api/users/me/google-link").header("Authorization", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.googleLinked").value(false));
        googleLogin(idToken).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GOOGLE_LOGIN_DISABLED"));
        passwordLogin(email, PASSWORD).andExpect(status().isOk());

        send(put("/api/users/me/google-link").header("Authorization", session),
                "{\"idToken\":\"%s\"}".formatted(googleToken("someone-else@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GOOGLE_EMAIL_MISMATCH"));
        send(put("/api/users/me/google-link").header("Authorization", session),
                "{\"idToken\":\"%s\"}".formatted(idToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.googleLinked").value(true));
        googleLogin(idToken).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Unverified registration: Google activates it and the unverified password stops working")
    void unverifiedRegistrationThenGoogle() throws Exception {
        String email = "pending@example.com";
        register(email, AccountStatus.PENDING_VERIFICATION);

        String session = bearer(googleLogin(googleToken(email)));

        methods(session).andExpect(jsonPath("$.data.hasPassword").value(false))
                .andExpect(jsonPath("$.data.googleLinked").value(true));
        passwordLogin(email, PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Google-only account: cannot unlink until a password is set through the reset code")
    void googleOnlyAccountSetsAPassword() throws Exception {
        String email = "new-google@example.com";
        String idToken = googleToken(email);
        String session = bearer(googleLogin(idToken));

        passwordLogin(email, PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        send(post("/api/auth/register"),
                "{\"email\":\"%s\",\"password\":\"%s\",\"confirmPassword\":\"%s\"}".formatted(email, PASSWORD, PASSWORD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
        mvc.perform(delete("/api/users/me/google-link").header("Authorization", session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_REQUIRED"));

        send(post("/api/auth/reset-password"),
                "{\"email\":\"%s\",\"otp\":\"123456\",\"newPassword\":\"%s\"}".formatted(email, PASSWORD))
                .andExpect(status().isOk());

        // Setting a password ends earlier sessions.
        methods(session).andExpect(status().isUnauthorized());
        String fresh = bearer(passwordLogin(email, PASSWORD));
        googleLogin(idToken).andExpect(status().isOk());
        methods(fresh).andExpect(jsonPath("$.data.hasPassword").value(true));
        mvc.perform(delete("/api/users/me/google-link").header("Authorization", fresh))
                .andExpect(status().isOk());
        // Linking changes must not sign the owner out.
        methods(fresh).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Password rules reject spaces and other symbols; sign-in methods require authentication")
    void passwordRulesAndSecurity() throws Exception {
        for (String weak : new String[] {"Abc 1234!", "Abc1234!#", "abc1234!"}) {
            send(post("/api/auth/register"),
                    "{\"email\":\"rules@example.com\",\"password\":\"%s\",\"confirmPassword\":\"%s\"}".formatted(weak, weak))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/users/me/sign-in-methods")).andExpect(status().isUnauthorized());
    }
}
