package com.lumintra.backend.commission;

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
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.lumintra.backend.commission.api.controller.DesignerDeadlineRecordController;
import com.lumintra.backend.commission.api.response.DesignerDeadlineRecordResponse;
import com.lumintra.backend.commission.application.GetDesignerDeadlineRecordUseCase;
import org.springframework.dao.DataAccessResourceFailureException;

@WebMvcTest(DesignerDeadlineRecordController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class DesignerDeadlineRecordControllerTest {

    private static final String PATH = "/api/management/designer/deadline-record";

    @Autowired MockMvc mvc;
    @MockitoBean GetDesignerDeadlineRecordUseCase record;
    @MockitoBean InternalEmployeeAccessService employees;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    @Test
    @DisplayName("N: a designer sees their own record in the standard envelope")
    void ownRecord() throws Exception {
        when(employees.requireActiveEmployeeId("42", Set.of("DESIGNER"))).thenReturn(5L);
        when(record.execute(5L)).thenReturn(new DesignerDeadlineRecordResponse(8, 7, 87, 1));

        mvc.perform(get(PATH).with(user("42").roles("DESIGNER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.onTimeRate").value(87))
                .andExpect(jsonPath("$.data.lateFlags").value(1));
    }

    @Test
    @DisplayName("A: guests get 401, other roles 403")
    void forbidden() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        for (String role : List.of("CUSTOMER", "STAFF", "MANAGER")) {
            mvc.perform(get(PATH).with(user("42").roles(role))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(record);
    }

    @Test
    @DisplayName("A: a database outage uses the standard error envelope without leaking details")
    void databaseOutage() throws Exception {
        when(employees.requireActiveEmployeeId("42", Set.of("DESIGNER"))).thenReturn(5L);
        when(record.execute(5L)).thenThrow(new DataAccessResourceFailureException("jdbc secret"));

        mvc.perform(get(PATH).with(user("42").roles("DESIGNER")))
                .andExpect(status().is5xxServerError())
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("jdbc secret"))));
    }
}
