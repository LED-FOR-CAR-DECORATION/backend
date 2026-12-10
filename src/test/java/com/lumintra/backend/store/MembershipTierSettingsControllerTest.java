package com.lumintra.backend.store;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import com.lumintra.backend.store.api.controller.MembershipTierSettingsController;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.application.ListMembershipTierSettingsUseCase;
import com.lumintra.backend.store.application.UpdateMembershipTierSettingsUseCase;
import com.lumintra.backend.store.domain.model.MemberTier;

import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

@WebMvcTest(MembershipTierSettingsController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class MembershipTierSettingsControllerTest {
    private static final String PUBLIC_PATH = "/api/store/membership-tiers";
    private static final String MANAGER_PATH = "/api/management/admin/store/membership-tiers";
    private static final String VALID_BODY =
            "{\"tiers\":[{\"tier\":\"GOLD\",\"displayName\":\"KIM CƯƠNG\",\"frameStyle\":\"LEGEND\"}]}";

    @Autowired MockMvc mvc;
    @MockitoBean ListMembershipTierSettingsUseCase listSettings;
    @MockitoBean UpdateMembershipTierSettingsUseCase updateSettings;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    @Test
    void listIsPublicAndWrappedInDataEnvelope() throws Exception {
        when(listSettings.execute()).thenReturn(List.of(
                new MembershipTierSettingResponse(MemberTier.BRONZE, "ĐỒNG", MemberTier.BRONZE)));

        mvc.perform(get(PUBLIC_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].tier").value("BRONZE"))
                .andExpect(jsonPath("$.data[0].displayName").value("ĐỒNG"))
                .andExpect(jsonPath("$.data[0].frameStyle").value("BRONZE"));
    }

    @Test
    void managerCanUpdate() throws Exception {
        when(updateSettings.execute(any())).thenReturn(List.of(
                new MembershipTierSettingResponse(MemberTier.GOLD, "KIM CƯƠNG", MemberTier.LEGEND)));

        mvc.perform(put(MANAGER_PATH).with(user("1").roles("MANAGER"))
                        .contentType("application/json").content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].displayName").value("KIM CƯƠNG"))
                .andExpect(jsonPath("$.data[0].frameStyle").value("LEGEND"));
    }

    @Test
    void rejectsUnauthorizedForbiddenAndInvalidRequests() throws Exception {
        mvc.perform(put(MANAGER_PATH).contentType("application/json").content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(MANAGER_PATH).with(user("1").roles("CUSTOMER"))
                        .contentType("application/json").content(VALID_BODY))
                .andExpect(status().isForbidden());
        for (String payload : List.of(
                "{}",
                "{\"tiers\":[]}",
                "{\"tiers\":[{\"tier\":\"GOLD\",\"displayName\":\"  \",\"frameStyle\":\"GOLD\"}]}",
                "{\"tiers\":[{\"tier\":\"GOLD\",\"displayName\":\"" + "x".repeat(41) + "\",\"frameStyle\":\"GOLD\"}]}",
                "{\"tiers\":[{\"tier\":\"GOLD\",\"displayName\":\"VÀNG\"}]}")) {
            mvc.perform(put(MANAGER_PATH).with(user("1").roles("MANAGER"))
                            .contentType("application/json").content(payload))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.details").isArray());
        }
        verifyNoInteractions(updateSettings);
    }

    @Test
    void databaseFailureUsesStandardErrorEnvelope() throws Exception {
        when(updateSettings.execute(any())).thenThrow(new DataAccessResourceFailureException("database down"));

        mvc.perform(put(MANAGER_PATH).with(user("1").roles("MANAGER"))
                        .contentType("application/json").content(VALID_BODY))
                .andExpect(status().is5xxServerError())
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.traceId").exists());
    }
}
