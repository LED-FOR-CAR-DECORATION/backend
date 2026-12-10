package com.lumintra.backend.commission.api.controller;

import static org.mockito.ArgumentMatchers.isNull;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.CustomerConversationList;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.CustomerConversationItem;
import com.lumintra.backend.commission.api.request.CommissionConversationFilterRequest;
import com.lumintra.backend.commission.application.ListCommissionConversationsUseCase;
import com.lumintra.backend.commission.api.request.CustomerCommissionFilterRequest;
import com.lumintra.backend.commission.api.request.SubmitCommissionRequest;
import com.lumintra.backend.commission.api.response.ApproveDeliverableCardResponse;
import com.lumintra.backend.commission.api.response.CommissionMessageResponse;
import com.lumintra.backend.commission.api.response.CustomerCommissionDetailResponse;
import com.lumintra.backend.commission.api.response.CustomerCommissionDetailResponse.CustomerCommissionAttachmentItem;
import com.lumintra.backend.commission.api.response.CustomerCommissionDetailResponse.CustomerDeliveredPreviewItem;
import com.lumintra.backend.commission.api.response.CustomerCommissionListResponse;
import com.lumintra.backend.commission.api.response.CustomerCommissionListResponse.CustomerCommissionSummaryItem;
import com.lumintra.backend.commission.application.ApproveDeliverableCardUseCase;
import com.lumintra.backend.commission.application.GetCustomerCommissionDetailUseCase;
import com.lumintra.backend.commission.application.ListCommissionMessagesUseCase;
import com.lumintra.backend.commission.application.SendCommissionMessageUseCase;
import com.lumintra.backend.commission.application.ListCustomerCommissionsUseCase;
import com.lumintra.backend.commission.application.SubmitCommissionUseCase;
import com.lumintra.backend.commission.domain.model.CommissionMessageSenderRole;
import com.lumintra.backend.commission.domain.model.CommissionMessageType;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.commission.CommissionNotFoundException;
import com.lumintra.backend.shared.exception.commission.CommissionOwnershipMismatchException;
import com.lumintra.backend.shared.exception.commission.CommissionTierNotFoundException;
import com.lumintra.backend.shared.exception.commission.InvalidCommissionRuleSelectionException;
import com.lumintra.backend.shared.exception.commission.InvalidCommissionStatusTransitionException;
import com.lumintra.backend.shared.exception.commission.PresetSelectionMismatchException;
import com.lumintra.backend.shared.response.PaginationMeta;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CommissionController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class CommissionControllerTest {

    private static final String MY_COMMISSIONS_PATH = "/api/commissions/my";
    private static final String COMMISSION_DETAIL_PATH = "/api/commissions/{id}";
    private static final String SUBMIT_COMMISSION_PATH = "/api/commissions";
    private static final String APPROVE_DELIVERABLE_CARD_PATH = "/api/commissions/{id}/deliverable-card/approve";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ListCustomerCommissionsUseCase listCustomerCommissionsUseCase;

    @MockitoBean
    private GetCustomerCommissionDetailUseCase getCustomerCommissionDetailUseCase;

    @MockitoBean
    private SubmitCommissionUseCase submitCommissionUseCase;

    @MockitoBean
    private ListCommissionMessagesUseCase listCommissionMessagesUseCase;

    @MockitoBean
    private ListCommissionConversationsUseCase listCommissionConversationsUseCase;

    @MockitoBean
    private SendCommissionMessageUseCase sendCommissionMessageUseCase;

    @MockitoBean
    private ApproveDeliverableCardUseCase approveDeliverableCardUseCase;

    @MockitoBean
    private InternalEmployeeAccessService internalEmployeeAccessService;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @MockitoBean
    private Tracer tracer;

    @Test
    @DisplayName("CMS-04 Controller UTCID01 [N]: Authenticated CUSTOMER lists personal commissions with default pagination")
    void listMyCommissions_customerRole_returns200OkWithPaginatedItems() throws Exception {
        CustomerCommissionSummaryItem item = CustomerCommissionSummaryItem.builder()
                .commissionId(501L)
                .title("Cyberpunk Neko Pixel Art")
                .tierCode("ADVANCED")
                .targetMatrixDimensions("32x64")
                .status(CommissionStatus.PENDING_PAYMENT)
                .initialPrice(new BigDecimal("180000.00"))
                .extraRevisionFee(BigDecimal.ZERO)
                .totalPrice(new BigDecimal("180000.00"))
                .revisionsUsed(0)
                .maxRevisions(3)
                .activePaymentCode("LMT-CMS-501")
                .quoteExpiresAt(Instant.parse("2026-11-19T10:00:00Z"))
                .createdAt(Instant.parse("2026-11-16T08:00:00Z"))
                .updatedAt(Instant.parse("2026-11-16T09:00:00Z"))
                .build();

        PaginationMeta meta = PaginationMeta.builder()
                .page(0)
                .size(20)
                .totalElements(1)
                .totalPages(1)
                .hasNext(false)
                .hasPrevious(false)
                .build();

        when(listCustomerCommissionsUseCase.execute(eq(10L), any(CustomerCommissionFilterRequest.class)))
                .thenReturn(CustomerCommissionListResponse.builder().items(List.of(item)).meta(meta).build());

        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].commissionId").value(501))
                .andExpect(jsonPath("$.data[0].title").value("Cyberpunk Neko Pixel Art"))
                .andExpect(jsonPath("$.data[0].tierCode").value("ADVANCED"))
                .andExpect(jsonPath("$.data[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.data[0].totalPrice").value(180000.00))
                .andExpect(jsonPath("$.data[0].activePaymentCode").value("LMT-CMS-501"))
                .andExpect(jsonPath("$.meta.page").value(0))
                .andExpect(jsonPath("$.meta.size").value(20))
                .andExpect(jsonPath("$.meta.totalElements").value(1));

        ArgumentCaptor<CustomerCommissionFilterRequest> captor = ArgumentCaptor.forClass(CustomerCommissionFilterRequest.class);
        verify(listCustomerCommissionsUseCase).execute(eq(10L), captor.capture());
        assertThat(captor.getValue().page()).isEqualTo(0);
        assertThat(captor.getValue().size()).isEqualTo(20);
        assertThat(captor.getValue().sortDirection()).isEqualTo("DESC");
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID02 [N]: Supports status filter, ASC sortDirection, and custom page/size")
    void listMyCommissions_withStatusAndAscSort_passesFilterToUseCase() throws Exception {
        PaginationMeta meta = PaginationMeta.builder()
                .page(1)
                .size(10)
                .totalElements(0)
                .totalPages(0)
                .hasNext(false)
                .hasPrevious(true)
                .build();

        when(listCustomerCommissionsUseCase.execute(eq(10L), any(CustomerCommissionFilterRequest.class)))
                .thenReturn(CustomerCommissionListResponse.builder().items(List.of()).meta(meta).build());

        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .param("status", "IN_PROGRESS")
                        .param("sortDirection", "asc")
                        .param("page", "1")
                        .param("size", "10")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.meta.page").value(1))
                .andExpect(jsonPath("$.meta.size").value(10));

        ArgumentCaptor<CustomerCommissionFilterRequest> captor = ArgumentCaptor.forClass(CustomerCommissionFilterRequest.class);
        verify(listCustomerCommissionsUseCase).execute(eq(10L), captor.capture());
        assertThat(captor.getValue().status()).isEqualTo(CommissionStatus.IN_PROGRESS);
        assertThat(captor.getValue().sortDirection()).isEqualTo("ASC");
        assertThat(captor.getValue().page()).isEqualTo(1);
        assertThat(captor.getValue().size()).isEqualTo(10);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID03 [B]: Negative page parameter returns 400 VALIDATION_FAILED")
    void listMyCommissions_negativePage_returns400() throws Exception {
        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .param("page", "-1")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(listCustomerCommissionsUseCase);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID04 [B]: Invalid sortDirection parameter returns 400 VALIDATION_FAILED")
    void listMyCommissions_invalidSortDirection_returns400() throws Exception {
        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .param("sortDirection", "RANDOM")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(listCustomerCommissionsUseCase);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID05 [B]: Page size exceeding 100 returns 400 VALIDATION_FAILED")
    void listMyCommissions_sizeExceedsMax_returns400() throws Exception {
        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .param("size", "101")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(listCustomerCommissionsUseCase);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID06 [A]: Unauthenticated request returns 401 UNAUTHORIZED")
    void listMyCommissions_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(listCustomerCommissionsUseCase);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID07 [A]: Non-customer role (STAFF) returns 403 FORBIDDEN")
    void listMyCommissions_staffRole_returns403() throws Exception {
        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("2").roles("STAFF"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(listCustomerCommissionsUseCase);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID08 [A]: Non-numeric customer principal in token returns 401 INVALID_CREDENTIALS")
    void listMyCommissions_nonNumericPrincipal_returns401() throws Exception {
        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("not-a-number").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        verifyNoInteractions(listCustomerCommissionsUseCase);
    }

    @Test
    @DisplayName("CMS-04 Controller UTCID09 [A]: Unexpected runtime exception returns 500 INTERNAL_SERVER_ERROR")
    void listMyCommissions_unexpectedException_returns500() throws Exception {
        when(listCustomerCommissionsUseCase.execute(eq(10L), any(CustomerCommissionFilterRequest.class)))
                .thenThrow(new RuntimeException("Database connection lost"));

        mockMvc.perform(get(MY_COMMISSIONS_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"));
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID10 [N]: Authenticated owning CUSTOMER retrieves commission details with activePaymentCode and delivered previews")
    void getMyCommissionDetail_owningCustomer_returns200OkWithFullDetail() throws Exception {
        CustomerCommissionAttachmentItem attachment = CustomerCommissionAttachmentItem.builder()
                .attachmentId(701L)
                .imageUrl("https://storage.googleapis.com/lumintra-buckets/commission-references/ref-1.png")
                .caption("Reference pose")
                .displayOrder(0)
                .createdAt(Instant.parse("2026-11-15T10:00:00Z"))
                .build();

        CustomerDeliveredPreviewItem preview = CustomerDeliveredPreviewItem.builder()
                .submissionId(9002L)
                .versionNumber(2)
                .imageUrl("https://storage.googleapis.com/lumintra-buckets/commission-drafts/shiba-v2.gif")
                .designerNote("Updated neon loop")
                .status(CommissionSubmissionStatus.STAFF_APPROVED)
                .deliveredAt(Instant.parse("2026-11-16T08:20:00Z"))
                .createdAt(Instant.parse("2026-11-16T07:45:00Z"))
                .build();

        CustomerCommissionDetailResponse detailResponse = CustomerCommissionDetailResponse.builder()
                .commissionId(501L)
                .customerId(10L)
                .title("Cyberpunk Shiba Inu Pixel Art")
                .description("Animated neon Shiba Inu winking")
                .tierCode("ADVANCED")
                .targetMatrixDimensions("64x64")
                .priceBreakdownJson("{\"tierCode\":\"ADVANCED\",\"basePrice\":350000.00}")
                .initialPrice(new BigDecimal("350000.00"))
                .extraRevisionFee(new BigDecimal("35000.00"))
                .totalPrice(new BigDecimal("385000.00"))
                .revisionsUsed(3)
                .maxRevisions(3)
                .status(CommissionStatus.AWAITING_EXTRA_PAYMENT)
                .activePaymentCode("LMTCMS501REV1")
                .chatActive(true)
                .createdAt(Instant.parse("2026-11-15T10:00:00Z"))
                .updatedAt(Instant.parse("2026-11-16T08:30:00Z"))
                .attachments(List.of(attachment))
                .deliveredPreviews(List.of(preview))
                .build();

        when(getCustomerCommissionDetailUseCase.execute(10L, 501L)).thenReturn(detailResponse);

        mockMvc.perform(get(COMMISSION_DETAIL_PATH, 501L)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.commissionId").value(501))
                .andExpect(jsonPath("$.data.customerId").value(10))
                .andExpect(jsonPath("$.data.title").value("Cyberpunk Shiba Inu Pixel Art"))
                .andExpect(jsonPath("$.data.status").value("AWAITING_EXTRA_PAYMENT"))
                .andExpect(jsonPath("$.data.activePaymentCode").value("LMTCMS501REV1"))
                .andExpect(jsonPath("$.data.chatActive").value(true))
                .andExpect(jsonPath("$.data.attachments[0].attachmentId").value(701))
                .andExpect(jsonPath("$.data.deliveredPreviews[0].submissionId").value(9002))
                .andExpect(jsonPath("$.data.deliveredPreviews[0].status").value("STAFF_APPROVED"));

        verify(getCustomerCommissionDetailUseCase).execute(10L, 501L);
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID11 [B]: Non-positive commission id path parameter returns 400 VALIDATION_FAILED")
    void getMyCommissionDetail_nonPositiveId_returns400() throws Exception {
        mockMvc.perform(get(COMMISSION_DETAIL_PATH, 0L)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(getCustomerCommissionDetailUseCase);
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID12 [B]: Non-numeric commission id path parameter returns 400 VALIDATION_FAILED")
    void getMyCommissionDetail_nonNumericId_returns400() throws Exception {
        mockMvc.perform(get(COMMISSION_DETAIL_PATH, "invalid-id")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(getCustomerCommissionDetailUseCase);
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID13 [A]: Unauthenticated detail request returns 401 UNAUTHORIZED")
    void getMyCommissionDetail_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get(COMMISSION_DETAIL_PATH, 501L)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(getCustomerCommissionDetailUseCase);
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID14 [A]: Non-customer role (DESIGNER) returns 403 FORBIDDEN")
    void getMyCommissionDetail_designerRole_returns403() throws Exception {
        mockMvc.perform(get(COMMISSION_DETAIL_PATH, 501L)
                        .with(SecurityMockMvcRequestPostProcessors.user("5").roles("DESIGNER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(getCustomerCommissionDetailUseCase);
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID15 [A]: Accessing another customer's commission returns 403 COMMISSION_OWNERSHIP_MISMATCH")
    void getMyCommissionDetail_ownershipMismatch_returns403() throws Exception {
        when(getCustomerCommissionDetailUseCase.execute(10L, 501L))
                .thenThrow(new CommissionOwnershipMismatchException("You do not have permission to access this commission request."));

        mockMvc.perform(get(COMMISSION_DETAIL_PATH, 501L)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMISSION_OWNERSHIP_MISMATCH"));
    }

    @Test
    @DisplayName("CMS-05 Controller UTCID16 [A]: Non-existent commission id returns 404 COMMISSION_NOT_FOUND")
    void getMyCommissionDetail_notFound_returns404() throws Exception {
        when(getCustomerCommissionDetailUseCase.execute(10L, 9999L))
                .thenThrow(new CommissionNotFoundException("Commission request not found with id: 9999"));

        mockMvc.perform(get(COMMISSION_DETAIL_PATH, 9999L)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMMISSION_NOT_FOUND"));
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID17 [N]: Authenticated CUSTOMER submits commission request returns 201 Created")
    void submitCommission_customerRole_returns201Created() throws Exception {
        CustomerCommissionDetailResponse response = CustomerCommissionDetailResponse.builder()
                .commissionId(501L)
                .customerId(10L)
                .title("Cyberpunk Shiba")
                .description("Shiba in neon rain")
                .tierCode("ADVANCED")
                .targetMatrixDimensions("32x32")
                .priceBreakdownJson("{}")
                .initialPrice(new BigDecimal("149000.00"))
                .extraRevisionFee(BigDecimal.ZERO)
                .totalPrice(new BigDecimal("149000.00"))
                .revisionsUsed(0)
                .maxRevisions(3)
                .status(CommissionStatus.PENDING_REVIEW)
                .createdAt(Instant.parse("2026-11-16T12:00:00Z"))
                .attachments(List.of())
                .deliveredPreviews(List.of())
                .build();

        when(submitCommissionUseCase.execute(eq(10L), any(SubmitCommissionRequest.class)))
                .thenReturn(response);

        String jsonPayload = """
                {
                  "title": "Cyberpunk Shiba",
                  "description": "Shiba in neon rain",
                  "tierCode": "ADVANCED",
                  "selectedOptions": [
                    { "configId": 1, "optionIds": [11] },
                    { "configId": 2, "optionIds": [21] },
                    { "configId": 3, "optionIds": [30] }
                  ],
                  "attachments": []
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.commissionId").value(501))
                .andExpect(jsonPath("$.data.tierCode").value("ADVANCED"))
                .andExpect(jsonPath("$.data.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.data.initialPrice").value(149000.00));
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID18 [A]: Unauthenticated request to submit commission returns 401 Unauthorized")
    void submitCommission_unauthenticated_returns401() throws Exception {
        String jsonPayload = """
                {
                  "title": "Cyberpunk Shiba",
                  "tierCode": "ADVANCED",
                  "selectedOptions": [{ "configId": 1, "optionIds": [11] }]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(submitCommissionUseCase);
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID19 [A]: Non-customer role returns 403 Forbidden")
    void submitCommission_staffRole_returns403() throws Exception {
        String jsonPayload = """
                {
                  "title": "Cyberpunk Shiba",
                  "tierCode": "ADVANCED",
                  "selectedOptions": [{ "configId": 1, "optionIds": [11] }]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("STAFF"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        verifyNoInteractions(submitCommissionUseCase);
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID20 [A]: Blank title or negative quantity returns 400 VALIDATION_FAILED")
    void submitCommission_blankTitle_returns400() throws Exception {
        String jsonPayload = """
                {
                  "title": "",
                  "tierCode": "ADVANCED",
                  "selectedOptions": [{ "configId": 1, "optionIds": [11] }]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(submitCommissionUseCase);
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID21 [A]: Invalid commission rule selection returns 400 INVALID_COMMISSION_RULE_SELECTION")
    void submitCommission_ruleViolation_returns400() throws Exception {
        when(submitCommissionUseCase.execute(eq(10L), any(SubmitCommissionRequest.class)))
                .thenThrow(new InvalidCommissionRuleSelectionException("Required rule 'FRAME_RANGE' must have a selection"));

        String jsonPayload = """
                {
                  "title": "GIF without frame range",
                  "tierCode": "CUSTOM",
                  "selectedOptions": [{ "configId": 1, "optionIds": [11] }]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_COMMISSION_RULE_SELECTION"));
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID22 [A]: Preset selection mismatch returns 400 PRESET_SELECTION_MISMATCH")
    void submitCommission_presetMismatch_returns400() throws Exception {
        when(submitCommissionUseCase.execute(eq(10L), any(SubmitCommissionRequest.class)))
                .thenThrow(new PresetSelectionMismatchException("Submitted selections do not match preset tier requirements"));

        String jsonPayload = """
                {
                  "title": "Preset Mismatch",
                  "tierCode": "BASIC",
                  "selectedOptions": [{ "configId": 1, "optionIds": [11] }]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRESET_SELECTION_MISMATCH"));
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID23 [A]: Tier not found returns 404 COMMISSION_TIER_NOT_FOUND")
    void submitCommission_tierNotFound_returns404() throws Exception {
        when(submitCommissionUseCase.execute(eq(10L), any(SubmitCommissionRequest.class)))
                .thenThrow(new CommissionTierNotFoundException("Pricing tier not found: UNKNOWN"));

        String jsonPayload = """
                {
                  "title": "Unknown Tier",
                  "tierCode": "UNKNOWN",
                  "selectedOptions": [{ "configId": 1, "optionIds": [11] }]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMMISSION_TIER_NOT_FOUND"));
    }

    @Test
    @DisplayName("CMS-03 Controller UTCID24 [N]: Submitting unified CUSTOM request with quantity and textValue binds cleanly")
    void submitCommission_customWithQuantityAndText_bindsCleanly() throws Exception {
        CustomerCommissionDetailResponse response = CustomerCommissionDetailResponse.builder()
                .commissionId(502L)
                .customerId(10L)
                .title("Animated Neon City")
                .tierCode("CUSTOM")
                .targetMatrixDimensions("32x32")
                .priceBreakdownJson("{}")
                .initialPrice(new BigDecimal("265000.00"))
                .extraRevisionFee(BigDecimal.ZERO)
                .totalPrice(new BigDecimal("265000.00"))
                .revisionsUsed(0)
                .maxRevisions(5)
                .status(CommissionStatus.PENDING_REVIEW)
                .createdAt(Instant.parse("2026-11-17T08:00:00Z"))
                .attachments(List.of())
                .deliveredPreviews(List.of())
                .build();

        when(submitCommissionUseCase.execute(eq(10L), any(SubmitCommissionRequest.class)))
                .thenReturn(response);

        String jsonPayload = """
                {
                  "title": "Animated Neon City",
                  "tierCode": "CUSTOM",
                  "selectedOptions": [
                    { "configId": 1, "optionIds": [11] },
                    { "configId": 2, "optionIds": [21] },
                    { "configId": 5, "quantity": 2 },
                    { "configId": 6, "textValue": "Purple and cyan neon palette" }
                  ]
                }
                """;

        mockMvc.perform(post(SUBMIT_COMMISSION_PATH)
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.commissionId").value(502))
                .andExpect(jsonPath("$.data.initialPrice").value(265000.00));

        ArgumentCaptor<SubmitCommissionRequest> captor = ArgumentCaptor.forClass(SubmitCommissionRequest.class);
        verify(submitCommissionUseCase).execute(eq(10L), captor.capture());
        assertThat(captor.getValue().tierCode()).isEqualTo("CUSTOM");
        assertThat(captor.getValue().selectedOptions()).hasSize(4);
        assertThat(captor.getValue().selectedOptions().get(2).quantity()).isEqualTo(2);
        assertThat(captor.getValue().selectedOptions().get(3).textValue()).isEqualTo("Purple and cyan neon palette");
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID01 [N]: Owning CUSTOMER approves Deliverable Card -> 200 COMPLETED")
    void approveDeliverableCard_customerRole_returns200Completed() throws Exception {
        ApproveDeliverableCardResponse response = ApproveDeliverableCardResponse.builder()
                .commissionId(105L)
                .commissionStatus(CommissionStatus.COMPLETED)
                .approvedSubmissionId(43L)
                .versionNumber(2)
                .submissionStatus(CommissionSubmissionStatus.CUSTOMER_ACCEPTED)
                .completedAt(Instant.parse("2026-11-18T10:00:00Z"))
                .systemMessage(CommissionMessageResponse.builder()
                        .messageId(1301L)
                        .commissionId(105L)
                        .senderRole(CommissionMessageSenderRole.SYSTEM)
                        .messageType(CommissionMessageType.SYSTEM)
                        .content("Khách hàng đã phê duyệt bản xem trước phiên bản 2. Yêu cầu thiết kế hiện đã hoàn tất.")
                        .createdAt(Instant.parse("2026-11-18T10:00:00Z"))
                        .build())
                .build();
        when(approveDeliverableCardUseCase.execute(105L, 501L)).thenReturn(response);

        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 105L)
                        .with(SecurityMockMvcRequestPostProcessors.user("501").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.commissionId").value(105))
                .andExpect(jsonPath("$.data.commissionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.approvedSubmissionId").value(43))
                .andExpect(jsonPath("$.data.submissionStatus").value("CUSTOMER_ACCEPTED"))
                .andExpect(jsonPath("$.data.systemMessage.messageType").value("SYSTEM"));

        verify(approveDeliverableCardUseCase).execute(105L, 501L);
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID02 [A]: AC01 - STAFF role cannot approve Deliverable Card -> 403")
    void approveDeliverableCard_staffRole_returns403() throws Exception {
        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 105L)
                        .with(SecurityMockMvcRequestPostProcessors.user("3").roles("STAFF"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        verifyNoInteractions(approveDeliverableCardUseCase);
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID03 [A]: Unauthenticated request -> 401")
    void approveDeliverableCard_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 105L)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(approveDeliverableCardUseCase);
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID04 [A]: AC01 - Non-owning CUSTOMER -> 403 COMMISSION_OWNERSHIP_MISMATCH")
    void approveDeliverableCard_notOwner_returns403() throws Exception {
        when(approveDeliverableCardUseCase.execute(105L, 777L))
                .thenThrow(new CommissionOwnershipMismatchException("You do not have permission to access this commission request."));

        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 105L)
                        .with(SecurityMockMvcRequestPostProcessors.user("777").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMISSION_OWNERSHIP_MISMATCH"));
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID05 [A]: Commission not PREVIEW_DELIVERED -> 409 INVALID_COMMISSION_STATUS_TRANSITION")
    void approveDeliverableCard_invalidStatus_returns409() throws Exception {
        when(approveDeliverableCardUseCase.execute(105L, 501L))
                .thenThrow(new InvalidCommissionStatusTransitionException("Cannot approve deliverable card for commission in status COMPLETED (must be PREVIEW_DELIVERED)"));

        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 105L)
                        .with(SecurityMockMvcRequestPostProcessors.user("501").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_COMMISSION_STATUS_TRANSITION"));
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID06 [A]: Commission not found -> 404 COMMISSION_NOT_FOUND")
    void approveDeliverableCard_notFound_returns404() throws Exception {
        when(approveDeliverableCardUseCase.execute(999L, 501L))
                .thenThrow(new CommissionNotFoundException("Commission request not found with id: 999"));

        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 999L)
                        .with(SecurityMockMvcRequestPostProcessors.user("501").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMMISSION_NOT_FOUND"));
    }

    @Test
    @DisplayName("CMS-18 Controller UTCID07 [B]: Non-positive id -> 400")
    void approveDeliverableCard_nonPositiveId_returns400() throws Exception {
        mockMvc.perform(post(APPROVE_DELIVERABLE_CARD_PATH, 0L)
                        .with(SecurityMockMvcRequestPostProcessors.user("501").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(approveDeliverableCardUseCase);
    }

    @Test
    @DisplayName("PERF-03 Controller UTCID01 [N]: CUSTOMER lists chat conversations with the latest message of each")
    void listMyConversations_customer_returnsItemsWithLastMessage() throws Exception {
        CustomerCommissionSummaryItem commission = CustomerCommissionSummaryItem.builder()
                .commissionId(501L)
                .title("Cyberpunk Neko Pixel Art")
                .status(CommissionStatus.IN_PROGRESS)
                .build();
        CommissionMessageResponse last = CommissionMessageResponse.builder()
                .messageId(9001L)
                .commissionId(501L)
                .senderRole(CommissionMessageSenderRole.STAFF)
                .messageType(CommissionMessageType.TEXT)
                .content("Ban nhap da xong")
                .build();
        PaginationMeta meta = PaginationMeta.builder().page(0).size(50).totalElements(1).totalPages(1).build();
        when(listCommissionConversationsUseCase.listForCustomer(eq(10L), any(CommissionConversationFilterRequest.class)))
                .thenReturn(new CustomerConversationList(List.of(new CustomerConversationItem(commission, last)), meta));

        mockMvc.perform(get("/api/commissions/conversations")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].commission.commissionId").value(501))
                .andExpect(jsonPath("$.data[0].lastMessage.messageId").value(9001))
                .andExpect(jsonPath("$.data[0].lastMessage.content").value("Ban nhap da xong"))
                .andExpect(jsonPath("$.meta.size").value(50));
    }

    @Test
    @DisplayName("PERF-03 Controller UTCID02 [A]: STAFF cannot use the customer conversation endpoint (403)")
    void listMyConversations_staff_returns403() throws Exception {
        mockMvc.perform(get("/api/commissions/conversations")
                        .with(SecurityMockMvcRequestPostProcessors.user("7").roles("STAFF")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(listCommissionConversationsUseCase);
    }

    @Test
    @DisplayName("PERF-04 Controller UTCID01 [N]: after/limit are forwarded to the incremental history use case")
    void listMessages_afterAndLimit_forwarded() throws Exception {
        when(listCommissionMessagesUseCase.execute(eq(501L), eq(10L), eq(CommissionMessageSenderRole.CUSTOMER),
                eq(9000L), isNull(), eq(20), eq(false)))
                .thenReturn(List.of(CommissionMessageResponse.builder().messageId(9001L).commissionId(501L).build()));

        mockMvc.perform(get("/api/commissions/{id}/messages", 501L)
                        .param("after", "9000")
                        .param("limit", "20")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].messageId").value(9001));
    }

    @Test
    @DisplayName("PERF-04 Controller UTCID02 [B]: limit above 200 returns 400 VALIDATION_FAILED")
    void listMessages_limitTooLarge_returns400() throws Exception {
        mockMvc.perform(get("/api/commissions/{id}/messages", 501L)
                        .param("after", "9000")
                        .param("limit", "500")
                        .with(SecurityMockMvcRequestPostProcessors.user("10").roles("CUSTOMER")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(listCommissionMessagesUseCase);
    }
}
