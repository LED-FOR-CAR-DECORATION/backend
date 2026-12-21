package com.lumintra.backend.commission;

import com.lumintra.backend.commission.api.controller.CommissionDeadlineAlertController;
import com.lumintra.backend.commission.api.response.CommissionDeadlineAlertResponse;
import com.lumintra.backend.commission.application.ListCommissionDeadlineAlertsUseCase;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CommissionDeadlineAlertController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class CommissionDeadlineAlertControllerTest {

    private static final String PATH = "/api/management/commissions/deadline-alerts";

    @Autowired MockMvc mvc;
    @MockitoBean ListCommissionDeadlineAlertsUseCase alerts;
    @MockitoBean InternalEmployeeAccessService employees;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    private static List<CommissionDeadlineAlertResponse> alert(long id) {
        return List.of(new CommissionDeadlineAlertResponse(
                id, "Logo", CommissionStatus.IN_PROGRESS, Instant.parse("2026-12-20T00:00:00Z"), true, "Lan"));
    }

    @Test
    @DisplayName("N: each role gets its own alerts, using the employee id behind the token")
    void byRole() throws Exception {
        when(employees.requireActiveEmployeeId("42", Set.of("DESIGNER"))).thenReturn(5L);
        when(employees.requireActiveEmployeeId("42", Set.of("STAFF"))).thenReturn(3L);
        when(alerts.forDesigner(eq(5L), any())).thenReturn(alert(1));
        when(alerts.forStaff(eq(3L), any())).thenReturn(alert(2));
        when(alerts.forManager(any())).thenReturn(alert(3));

        int expected = 1;
        for (String role : List.of("DESIGNER", "STAFF", "MANAGER")) {
            mvc.perform(get(PATH).with(user("42").roles(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].commissionId").value(expected++))
                    .andExpect(jsonPath("$.data[0].overdue").value(true))
                    .andExpect(jsonPath("$.data[0].designerName").value("Lan"));
        }
    }

    @Test
    @DisplayName("A: guests get 401, customers and admins 403")
    void forbidden() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        for (String role : List.of("CUSTOMER", "ADMIN")) {
            mvc.perform(get(PATH).with(user("42").roles(role))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(alerts);
    }
}
