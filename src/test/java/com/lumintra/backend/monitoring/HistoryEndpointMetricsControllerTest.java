package com.lumintra.backend.monitoring;

import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.monitoring.api.controller.SystemMetricsController;
import com.lumintra.backend.monitoring.api.request.HistoryEndpointMetricsRequest;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsItem;
import com.lumintra.backend.monitoring.api.response.EndpointMetricsListMeta;
import com.lumintra.backend.monitoring.application.GetLiveSystemMetricsUseCase;
import com.lumintra.backend.monitoring.application.GetMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.application.ListEndpointMetricsHistoryUseCase;
import com.lumintra.backend.monitoring.application.ListLiveEndpointMetricsUseCase;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.monitoring.InvalidMetricsRangeException;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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
class HistoryEndpointMetricsControllerTest {

    private static final String PATH = "/api/management/admin/system/metrics/history/endpoints";
    private static final String FROM = "2026-11-28T00:00:00+07:00";
    private static final String TO = "2026-11-29T00:00:00+07:00";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ListEndpointMetricsHistoryUseCase useCase;

    @MockitoBean
    private ListLiveEndpointMetricsUseCase listLiveEndpointMetricsUseCase;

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
    @DisplayName("UTCID01 [N]: AC01/AC05 ADMIN receives 200 with rows in data and paging plus the range used in meta")
    void admin_returns200() throws Exception {
        when(useCase.execute(any(HistoryEndpointMetricsRequest.class))).thenReturn(sampleResult());

        mockMvc.perform(range(get(PATH)).with(user("1").roles("ADMIN")).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].uri").value("/api/management/staff/orders/{id}"))
                .andExpect(jsonPath("$.data[0].count").value(980))
                .andExpect(jsonPath("$.data[0].p95LatencyMs").value(3000.0))
                .andExpect(jsonPath("$.meta.totalElements").value(1))
                .andExpect(jsonPath("$.meta.from").value(FROM))
                .andExpect(jsonPath("$.meta.to").value(TO));
    }

    @Test
    @DisplayName("UTCID02 [N]: AC02/AC04 from, to, paging, sort and filters are bound from the query; paging and sort default like the live list")
    void parametersBound() throws Exception {
        when(useCase.execute(any(HistoryEndpointMetricsRequest.class))).thenReturn(sampleResult());

        mockMvc.perform(range(get(PATH))
                        .param("sortBy", "maxLatencyMs")
                        .param("method", "GET")
                        .param("method", "PUT")
                        .param("uri", "staff")
                        .param("minServerErrors", "1")
                        .with(user("1").roles("ADMIN")))
                .andExpect(status().isOk());

        ArgumentCaptor<HistoryEndpointMetricsRequest> captor = ArgumentCaptor.forClass(HistoryEndpointMetricsRequest.class);
        verify(useCase).execute(captor.capture());
        HistoryEndpointMetricsRequest request = captor.getValue();
        assertThat(request.getFrom()).isEqualTo(OffsetDateTime.parse(FROM));
        assertThat(request.getTo()).isEqualTo(OffsetDateTime.parse(TO));
        assertThat(request.getSortBy()).isEqualTo("maxLatencyMs");
        assertThat(request.getSortDirection()).isEqualTo("DESC");
        assertThat(request.getPage()).isZero();
        assertThat(request.getSize()).isEqualTo(20);
        assertThat(request.getMethod()).containsExactly("GET", "PUT");
        assertThat(request.getUri()).isEqualTo("staff");
        assertThat(request.getMinServerErrors()).isEqualTo(1L);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(value = {
            "missing from;      to=" + TO,
            "missing to;        from=" + FROM,
            "unparseable to;    from=" + FROM + "&to=tomorrow",
            "bad sortBy;        from=" + FROM + "&to=" + TO + "&sortBy=latency",
            "bad size;          from=" + FROM + "&to=" + TO + "&size=500",
            "bad method;        from=" + FROM + "&to=" + TO + "&method=patch",
            "error rate > 1;    from=" + FROM + "&to=" + TO + "&maxErrorRate=2",
            "min above max;     from=" + FROM + "&to=" + TO + "&minP99LatencyMs=900&maxP99LatencyMs=100"
    }, delimiter = ';')
    @DisplayName("UTCID03 [A]: AC02/AC04 missing or malformed parameters return 400 VALIDATION_FAILED")
    void invalidParameters_return400(String caseName, String query) throws Exception {
        MockHttpServletRequestBuilder builder = get(PATH).with(user("1").roles("ADMIN")).accept(MediaType.APPLICATION_JSON);
        for (String pair : query.trim().split("&")) {
            String[] parts = pair.split("=", 2);
            builder = builder.param(parts[0], parts[1]);
        }

        mockMvc.perform(builder)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(useCase);
    }

    @Test
    @DisplayName("UTCID04 [A]: AC02 a range the use case rejects returns 400 INVALID_METRICS_RANGE with its message")
    void invalidRange_returns400() throws Exception {
        when(useCase.execute(any(HistoryEndpointMetricsRequest.class)))
                .thenThrow(new InvalidMetricsRangeException("from must be before to"));

        mockMvc.perform(range(get(PATH)).with(user("1").roles("ADMIN")).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_METRICS_RANGE"))
                .andExpect(jsonPath("$.message").value("from must be before to"));
    }

    @Test
    @DisplayName("UTCID05 [A]: AC01 an unauthenticated request returns 401")
    void unauthenticated_returns401() throws Exception {
        mockMvc.perform(range(get(PATH)).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(useCase);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"MANAGER", "STAFF", "DESIGNER", "CUSTOMER"})
    @DisplayName("UTCID06 [B]: AC01 non-admin roles, including MANAGER, receive 403")
    void nonAdmin_returns403(String role) throws Exception {
        mockMvc.perform(range(get(PATH)).with(user("5").roles(role)).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(useCase);
    }

    private static MockHttpServletRequestBuilder range(MockHttpServletRequestBuilder builder) {
        return builder.param("from", FROM).param("to", TO);
    }

    private static ListEndpointMetricsHistoryUseCase.Result sampleResult() {
        return new ListEndpointMetricsHistoryUseCase.Result(
                List.of(new EndpointMetricsItem("GET", "/api/management/staff/orders/{id}", 980, 0.7, 1539.8, 1500.0,
                        3000.0, 5000.0, 5523.8, 0, 0, 0.0)),
                new EndpointMetricsListMeta(0, 20, 1, 1, false, false,
                        OffsetDateTime.parse(FROM), OffsetDateTime.parse(TO)));
    }
}
