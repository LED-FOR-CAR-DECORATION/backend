package com.lumintra.backend.iam.api.controller;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lumintra.backend.iam.api.request.UpdateCurrentProfileCoverRequest;
import com.lumintra.backend.iam.api.response.CurrentProfileResponse;
import com.lumintra.backend.iam.application.UpdateCurrentProfileCoverUseCase;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;

import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

@WebMvcTest(UpdateUserProfileCoverController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class UpdateUserProfileCoverControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean UpdateCurrentProfileCoverUseCase useCase;
    @MockitoBean JwtTokenProvider tokenProvider;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;
    static final String COVER = "https://storage.googleapis.com/bucket/users/42/cover/c.png";
    static final String BODY = "{\"cover\":\"  " + COVER + "  \"}";

    static CurrentProfileResponse profile(String cover, String role) {
        return new CurrentProfileResponse(
                42L, "An", "user@example.com", null, "https://example.com/a.png", cover, List.of(role));
    }

    @Test
    @DisplayName("N: Customer sets own cover with trimmed URL and gets the standard envelope")
    void customerSetsCover() throws Exception {
        when(useCase.execute(eq("42"), any())).thenReturn(profile(COVER, "CUSTOMER"));
        mvc.perform(
                        put("/api/users/me/cover")
                                .with(user("42").roles("CUSTOMER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cover").value(COVER))
                .andExpect(jsonPath("$.data.avatar").value("https://example.com/a.png"));
        verify(useCase).execute("42", new UpdateCurrentProfileCoverRequest(COVER));
    }

    @Test
    @DisplayName("N: Employee can set own cover")
    void employeeSetsCover() throws Exception {
        when(useCase.execute(eq("42"), any())).thenReturn(profile(COVER, "STAFF"));
        mvc.perform(
                        put("/api/users/me/cover")
                                .with(user("42").roles("STAFF"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("STAFF"));
    }

    @Test
    @DisplayName("B: Null or blank cover removes the cover")
    void removeCover() throws Exception {
        when(useCase.execute(eq("42"), any())).thenReturn(profile(null, "CUSTOMER"));
        for (String body : new String[] {"{}", "{\"cover\":null}", "{\"cover\":\"   \"}"}) {
            mvc.perform(
                            put("/api/users/me/cover")
                                    .with(user("42"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.cover").doesNotExist());
        }
        verify(useCase, times(3)).execute("42", new UpdateCurrentProfileCoverRequest(null));
    }

    @Test
    @DisplayName("A: Anonymous requests are rejected before the use case")
    void anonymous() throws Exception {
        mvc.perform(put("/api/users/me/cover").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(useCase);
    }

    @Test
    @DisplayName("A: Non-HTTP or over-long cover URL returns field validation errors")
    void invalidCover() throws Exception {
        String tooLong = "https://example.com/" + "a".repeat(240);
        for (String cover : new String[] {"javascript:alert(1)", "ftp://example.com/a.png", tooLong}) {
            mvc.perform(
                            put("/api/users/me/cover")
                                    .with(user("42"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"cover\":\"" + cover + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.details[0].field").value("cover"));
        }
        verifyNoInteractions(useCase);
    }

    @Test
    @DisplayName("A: Malformed JSON returns the standard validation envelope")
    void malformedBody() throws Exception {
        mvc.perform(
                        put("/api/users/me/cover")
                                .with(user("42"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(useCase);
    }

    @Test
    @DisplayName("A: Missing profile returns 404")
    void missingProfile() throws Exception {
        when(useCase.execute(anyString(), any()))
                .thenThrow(new UserNotFoundException("Customer profile not found."));
        mvc.perform(
                        put("/api/users/me/cover")
                                .with(user("42"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    @DisplayName("A: Inactive account returns 403")
    void inactive() throws Exception {
        when(useCase.execute(anyString(), any()))
                .thenThrow(new org.springframework.security.access.AccessDeniedException("Inactive"));
        mvc.perform(
                        put("/api/users/me/cover")
                                .with(user("42"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A: Persistence failure returns safe 500 in the standard error envelope")
    void storageFailure() throws Exception {
        when(useCase.execute(anyString(), any()))
                .thenThrow(
                        new org.springframework.dao.DataAccessResourceFailureException(
                                "private storage details"));
        mvc.perform(
                        put("/api/users/me/cover")
                                .with(user("42"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}
