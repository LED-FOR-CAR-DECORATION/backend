package com.lumintra.backend.monitoring;

import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.monitoring.api.controller.SystemMetricsController;
import com.lumintra.backend.monitoring.api.request.LiveEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsListMeta;
import com.lumintra.backend.monitoring.application.GetLiveSystemMetricsUseCase;
import com.lumintra.backend.monitoring.application.GetMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.application.ListEndpointMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.application.ListLiveEndpointMetricsUseCase;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SystemMetricsController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class LiveEndpointMetricsControllerTest {

    private static final String PATH = "/api/management/admin/system/metrics/endpoints";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ListLiveEndpointMetricsUseCase useCase;

    @MockitoBean
    private ListEndpointMetricsHistoryUseCase listEndpointMetricsHistoryUseCase;

    @MockitoBean
    private GetLiveSystemMetricsUseCase liveSystemMetricsUseCase;

    @MockitoBean
    private GetMetricsHistoryUseCase metricsHistoryUseCase;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @MockitoBean
    private Tracer tracer;

    @Test
    @DisplayName("UTCID01 [N]: AC01/AC03/AC09 ADMIN receives 200 with rows in data and paging plus range in meta")
    void admin_returns200() throws Exception {
        when(useCase.execute(any(LiveEndpointMetricsRequest.class))).thenReturn(sampleResult());

        mockMvc.perform(get(PATH).with(user("1").roles("ADMIN")).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].method").value("GET"))
                .andExpect(jsonPath("$.data[0].uri").value("/api/orders/{id}"))
                .andExpect(jsonPath("$.data[0].requestsPerMinute").value(0.8))
                .andExpect(jsonPath("$.data[0].p50LatencyMs").value(100.0))
                .andExpect(jsonPath("$.data[0].errorRate").value(0.0833))
                .andExpect(jsonPath("$.meta.page").value(0))
                .andExpect(jsonPath("$.meta.totalElements").value(1))
                .andExpect(jsonPath("$.meta.hasNext").value(false))
                .andExpect(jsonPath("$.meta.from").value("2026-11-29T09:45:00+07:00"))
                .andExpect(jsonPath("$.meta.to").value("2026-11-29T10:00:00+07:00"));
    }

    @Test
    @DisplayName("UTCID02 [N]: AC02/AC03/AC05 omitted parameters default to window=15m, page=0, size=20, sortBy=p95LatencyMs, DESC")
    void defaults_applied() throws Exception {
        when(useCase.execute(any(LiveEndpointMetricsRequest.class))).thenReturn(sampleResult());

        mockMvc.perform(get(PATH).with(user("1").roles("ADMIN"))).andExpect(status().isOk());

        LiveEndpointMetricsRequest request = captured();
        assertThat(request.getWindow()).isEqualTo("15m");
        assertThat(request.getPage()).isZero();
        assertThat(request.getSize()).isEqualTo(20);
        assertThat(request.getSortBy()).isEqualTo("p95LatencyMs");
        assertThat(request.getSortDirection()).isEqualTo("DESC");
        assertThat(request.getMethod()).isNull();
    }

    @Test
    @DisplayName("UTCID03 [N]: AC05-AC07 sort, repeated method, uri and number filters are bound from the query")
    void parametersBound() throws Exception {
        when(useCase.execute(any(LiveEndpointMetricsRequest.class))).thenReturn(sampleResult());

        mockMvc.perform(get(PATH)
                        .param("window", "60m")
                        .param("page", "2")
                        .param("size", "50")
                        .param("sortBy", "errorRate")
                        .param("sortDirection", "asc")
                        .param("method", "GET")
                        .param("method", "POST")
                        .param("uri", "orders")
                        .param("minCount", "10")
                        .param("maxP95LatencyMs", "750.5")
                        .param("minErrorRate", "0.01")
                        .with(user("1").roles("ADMIN")))
                .andExpect(status().isOk());

        LiveEndpointMetricsRequest request = captured();
        assertThat(request.getWindow()).isEqualTo("60m");
        assertThat(request.getPage()).isEqualTo(2);
        assertThat(request.getSize()).isEqualTo(50);
        assertThat(request.getSortBy()).isEqualTo("errorRate");
        assertThat(request.getSortDirection()).isEqualTo("ASC");
        assertThat(request.getMethod()).containsExactly("GET", "POST");
        assertThat(request.getUri()).isEqualTo("orders");
        assertThat(request.getMinCount()).isEqualTo(10L);
        assertThat(request.getMaxP95LatencyMs()).isEqualTo(750.5);
        assertThat(request.getMinErrorRate()).isEqualTo(0.01);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
            "window, 10m",
            "sortBy, latency",
            "sortDirection, UP",
            "page, -1",
            "size, 0",
            "size, 101",
            "size, abc",
            "method, get",
            "minCount, -1",
            "maxAvgLatencyMs, -0.5",
            "minErrorRate, 1.5"
    })
    @DisplayName("UTCID04 [A]: AC08 invalid window, paging, sort or filter values return 400 VALIDATION_FAILED")
    void invalidParameter_returns400(String name, String value) throws Exception {
        mockMvc.perform(get(PATH)
                        .param(name, value)
                        .with(user("1").roles("ADMIN"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(useCase);
    }

    @ParameterizedTest(name = "{0} > {2}")
    @CsvSource({
            "minCount, 10, maxCount, 5",
            "minRequestsPerMinute, 2, maxRequestsPerMinute, 1",
            "minAvgLatencyMs, 500, maxAvgLatencyMs, 100",
            "minP50LatencyMs, 500, maxP50LatencyMs, 100",
            "minP95LatencyMs, 500, maxP95LatencyMs, 100",
            "minP99LatencyMs, 500, maxP99LatencyMs, 100",
            "minMaxLatencyMs, 500, maxMaxLatencyMs, 100",
            "minClientErrors, 3, maxClientErrors, 1",
            "minServerErrors, 3, maxServerErrors, 1",
            "minErrorRate, 0.5, maxErrorRate, 0.1"
    })
    @DisplayName("UTCID05 [A]: AC08 a min greater than its max returns 400 VALIDATION_FAILED")
    void minAboveMax_returns400(String minName, String min, String maxName, String max) throws Exception {
        mockMvc.perform(get(PATH)
                        .param(minName, min)
                        .param(maxName, max)
                        .with(user("1").roles("ADMIN"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(useCase);
    }

    @Test
    @DisplayName("UTCID06 [B]: AC07 equal min and max are allowed")
    void equalMinMax_allowed() throws Exception {
        when(useCase.execute(any(LiveEndpointMetricsRequest.class))).thenReturn(sampleResult());

        mockMvc.perform(get(PATH)
                        .param("minCount", "5")
                        .param("maxCount", "5")
                        .with(user("1").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("UTCID07 [A]: AC01 an unauthenticated request returns 401")
    void unauthenticated_returns401() throws Exception {
        mockMvc.perform(get(PATH).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(useCase);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"MANAGER", "STAFF", "DESIGNER", "CUSTOMER"})
    @DisplayName("UTCID08 [B]: AC01 non-admin roles, including MANAGER, receive 403")
    void nonAdmin_returns403(String role) throws Exception {
        mockMvc.perform(get(PATH).with(user("5").roles(role)).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(useCase);
    }

    private LiveEndpointMetricsRequest captured() {
        ArgumentCaptor<LiveEndpointMetricsRequest> captor = ArgumentCaptor.forClass(LiveEndpointMetricsRequest.class);
        verify(useCase).execute(captor.capture());
        return captor.getValue();
    }

    private static ListLiveEndpointMetricsUseCase.Result sampleResult() {
        return new ListLiveEndpointMetricsUseCase.Result(
                List.of(new EndpointMetricsItem("GET", "/api/orders/{id}", 12, 0.8, 120.5, 100.0, 200.0, 200.0, 180.2, 1, 1, 0.0833)),
                new EndpointMetricsListMeta(0, 20, 1, 1, false, false,
                        OffsetDateTime.parse("2026-11-29T09:45:00+07:00"),
                        OffsetDateTime.parse("2026-11-29T10:00:00+07:00")));
    }
}
