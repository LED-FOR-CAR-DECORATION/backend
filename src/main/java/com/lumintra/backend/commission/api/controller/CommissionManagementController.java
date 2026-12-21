package com.lumintra.backend.commission.api.controller;

import com.lumintra.backend.commission.api.request.CommissionConversationFilterRequest;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.StaffConversationItem;
import com.lumintra.backend.commission.api.response.CommissionConversationResponse.StaffConversationList;
import com.lumintra.backend.commission.application.ListCommissionConversationsUseCase;
import com.lumintra.backend.commission.api.request.AssignCommissionRequest;
import com.lumintra.backend.commission.api.request.DesignerCommissionQueueFilterRequest;
import com.lumintra.backend.commission.api.request.ReviewCommissionSubmissionRequest;
import com.lumintra.backend.commission.api.request.StaffCommissionQueueFilterRequest;
import com.lumintra.backend.commission.api.request.SubmitCommissionDraftRequest;
import com.lumintra.backend.commission.api.request.RejectCommissionDraftRequest;
import com.lumintra.backend.commission.api.request.RejectCommissionRequest;
import com.lumintra.backend.commission.api.request.StaffCommissionQueueFilterRequest;
import com.lumintra.backend.commission.api.request.UploadCommissionDraftRequest;
import com.lumintra.backend.commission.api.response.ApproveCommissionResponse;
import com.lumintra.backend.commission.api.response.AssignCommissionResponse;
import com.lumintra.backend.commission.api.response.CommissionSubmissionResponse;
import com.lumintra.backend.commission.api.response.DesignerCommissionQueueResponse;
import com.lumintra.backend.commission.api.response.DesignerCommissionQueueResponse.DesignerCommissionQueueItem;
import com.lumintra.backend.commission.api.response.ManagementCommissionDetailResponse;
import com.lumintra.backend.commission.api.response.PostDeliverableCardResponse;
import com.lumintra.backend.commission.api.response.RejectCommissionDraftResponse;
import com.lumintra.backend.commission.api.response.RejectCommissionResponse;
import com.lumintra.backend.commission.api.response.StaffCommissionQueueResponse;
import com.lumintra.backend.commission.api.response.StaffCommissionQueueResponse.StaffCommissionQueueItem;
import com.lumintra.backend.commission.api.response.UploadCommissionDraftResponse;
import com.lumintra.backend.commission.application.ApproveCommissionRequestUseCase;
import com.lumintra.backend.commission.application.AssignCommissionToDesignerUseCase;
import com.lumintra.backend.commission.application.GetDesignerCommissionQueueUseCase;
import com.lumintra.backend.commission.application.GetManagementCommissionDetailUseCase;
import com.lumintra.backend.commission.application.GetStaffCommissionQueueUseCase;
import com.lumintra.backend.commission.application.ReviewCommissionSubmissionUseCase;
import com.lumintra.backend.commission.application.SubmitCommissionDraftUseCase;
import com.lumintra.backend.commission.application.PostDeliverableCardUseCase;
import com.lumintra.backend.commission.application.RejectCommissionDraftUseCase;
import com.lumintra.backend.commission.application.RejectCommissionRequestUseCase;
import com.lumintra.backend.commission.application.UploadCommissionDraftUseCase;
import com.lumintra.backend.shared.exception.ErrorResponse;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.DesignerSkillLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.response.ApiResponse;
import com.lumintra.backend.shared.response.PaginationMeta;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Tag(
        name = "Commission Management",
        description = "Internal management endpoints for staff, managers, and admins to inspect and process commission queues"
)
@RestController
@RequestMapping("/api/management/commissions")
@RequiredArgsConstructor
public class CommissionManagementController {
    private static final Set<String> MANAGEMENT_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");
    private static final Set<String> DESIGNER_ROLES = Set.of("DESIGNER");

    private final GetStaffCommissionQueueUseCase getStaffCommissionQueueUseCase;
    private final GetManagementCommissionDetailUseCase getManagementCommissionDetailUseCase;
    private final ApproveCommissionRequestUseCase approveCommissionRequestUseCase;
    private final AssignCommissionToDesignerUseCase assignCommissionToDesignerUseCase;
    private final GetDesignerCommissionQueueUseCase getDesignerCommissionQueueUseCase;
    private final ListCommissionConversationsUseCase listCommissionConversationsUseCase;
    private final SubmitCommissionDraftUseCase submitCommissionDraftUseCase;
    private final ReviewCommissionSubmissionUseCase reviewCommissionSubmissionUseCase;
    private final RejectCommissionRequestUseCase rejectCommissionRequestUseCase;
    private final UploadCommissionDraftUseCase uploadCommissionDraftUseCase;
    private final RejectCommissionDraftUseCase rejectCommissionDraftUseCase;
    private final PostDeliverableCardUseCase postDeliverableCardUseCase;
    private final EmployeeLookupService employeeLookupService;
    private final DesignerSkillLookupService designerSkillLookupService;
    private final InternalEmployeeAccessService internalEmployeeAccessService;

    @GetMapping("/designers")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @Operation(summary = "List active designers for Commission assignment")
    public ResponseEntity<ApiResponse<List<DesignerOption>>> listDesigners(
            @RequestParam(required = false) String search,
            @Parameter(description = "Only designers holding this skill (case-insensitive exact name)")
            @RequestParam(required = false) String skill,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        if (page == null && size == null && (search == null || search.isBlank())
                && (skill == null || skill.isBlank())) {
            return ResponseEntity.ok(ApiResponse.success(
                    toDesignerOptions(employeeLookupService.findActiveDesigners())));
        }

        int resolvedPage = page == null ? 0 : Math.max(0, page);
        int resolvedSize = size == null ? 5 : Math.min(Math.max(1, size), 50);
        var designerPage = employeeLookupService.findActiveDesigners(
                search, skill, PageRequest.of(resolvedPage, resolvedSize));
        return ResponseEntity.ok(ApiResponse.success(
                toDesignerOptions(designerPage.getContent()), PaginationMeta.from(designerPage)));
    }

    @GetMapping("/designers/skills")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @Operation(summary = "List distinct skills of active designers, for filtering the designer list")
    public ResponseEntity<ApiResponse<List<String>>> listDesignerSkills() {
        return ResponseEntity.ok(ApiResponse.success(designerSkillLookupService.findActiveDesignerSkillNames()));
    }

    private List<DesignerOption> toDesignerOptions(List<EmployeeProfileSnapshot> designers) {
        Map<Long, List<String>> skills = designerSkillLookupService.findSkillNamesByEmployeeIds(
                designers.stream().map(EmployeeProfileSnapshot::employeeId).toList());
        return designers.stream()
                .map(profile -> new DesignerOption(
                        profile.employeeId(), profile.fullName(), skills.getOrDefault(profile.employeeId(), List.of())))
                .toList();
    }

    public record DesignerOption(Long designerId, String fullName, List<String> skills) {}

    @Operation(
            summary = "View staff commission queue",
            description = "Retrieves a paginated list of custom artwork commission requests across all customers with global visibility, supporting filtering by status across all 13 states and sorting by submission date.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Staff commission queue retrieved successfully",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = StaffCommissionQueueResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Invalid filter parameters (e.g. invalid page index, size, or sort direction)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "ValidationError",
                                    value = """
                                            {
                                              "code": "VALIDATION_FAILED",
                                              "message": "Validation failed for request arguments",
                                              "status": 400,
                                              "timestamp": "2026-11-17T08:00:00Z",
                                              "traceId": "trace-101",
                                              "details": {
                                                "page": "page must be greater than or equal to 0"
                                              }
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "UnauthorizedExample",
                                    value = """
                                            {
                                              "code": "UNAUTHORIZED",
                                              "message": "Authentication is required.",
                                              "status": 401,
                                              "timestamp": "2026-11-17T08:00:00Z",
                                              "traceId": "trace-401",
                                              "details": []
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not permitted (requires STAFF, MANAGER, or ADMIN)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "ForbiddenRoleExample",
                                    value = """
                                            {
                                              "code": "FORBIDDEN",
                                              "message": "Access is denied.",
                                              "status": 403,
                                              "timestamp": "2026-11-17T08:00:00Z",
                                              "traceId": "trace-403",
                                              "details": []
                                            }
                                            """
                            )
                    )
            )
    })
    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<StaffCommissionQueueItem>>> getStaffCommissionQueue(
            Authentication authentication,
            @Valid @ModelAttribute StaffCommissionQueueFilterRequest filterRequest
    ) {
        StaffCommissionQueueResponse response =
                getStaffCommissionQueueUseCase.execute(filterRequest, plainStaffId(authentication));
        return ResponseEntity.ok(ApiResponse.success(response.items(), response.meta()));
    }

    @Operation(
            summary = "List commission chat conversations (PERF-03)",
            description = "Paginated internal inbox: chat-readable commissions (paid/active or COMPLETED), most recently "
                    + "updated first, each with its latest chat message. assigned=true limits to conversations assigned "
                    + "to the caller.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @GetMapping("/conversations")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<StaffConversationItem>>> listConversations(
            Authentication authentication,
            @Valid @ModelAttribute CommissionConversationFilterRequest filterRequest
    ) {
        Long employeeId = filterRequest != null && filterRequest.assignedOnly()
                ? requireEmployeeId(authentication, Set.of("STAFF", "ADMIN"))
                : null;
        StaffConversationList result = listCommissionConversationsUseCase.listForStaff(
                employeeId, filterRequest, plainStaffId(authentication));
        return ResponseEntity.ok(ApiResponse.success(result.items(), result.meta()));
    }

    @Operation(
            summary = "View designer commission queue (CMS-14)",
            description = "Retrieves a paginated list of commission requests assigned specifically to the authenticated designer, with optional filtering by status and sorting by submission date.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Designer commission queue retrieved successfully",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - Invalid pagination or filter parameters",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not DESIGNER",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @GetMapping("/assigned")
    @PreAuthorize("hasRole('DESIGNER')")
    public ResponseEntity<ApiResponse<List<DesignerCommissionQueueItem>>> getDesignerCommissionQueue(
            Authentication authentication,
            @Valid @ModelAttribute DesignerCommissionQueueFilterRequest filterRequest
    ) {
        Long designerId = requireEmployeeId(authentication, DESIGNER_ROLES);
        DesignerCommissionQueueResponse response = getDesignerCommissionQueueUseCase.execute(designerId, filterRequest);
        return ResponseEntity.ok(ApiResponse.success(response.items(), response.meta()));
    }

    @Operation(
            summary = "View management commission details",
            description = "Retrieves complete management details for a commission ticket, including full internal draft submission history, customer details, assignment info, SLA timestamps, and active payment code. Restricted to STAFF, MANAGER, ADMIN, or the assigned DESIGNER.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Management commission details retrieved successfully",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ManagementCommissionDetailResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Invalid commission identifier (e.g. id <= 0)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not permitted or designer is not assigned to this ticket",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN', 'DESIGNER')")
    public ResponseEntity<ApiResponse<ManagementCommissionDetailResponse>> getManagementCommissionDetail(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id
    ) {
        boolean isPrivileged = hasPrivilegedManagementRole(authentication);
        Long callerId = requireEmployeeId(authentication, isPrivileged ? MANAGEMENT_ROLES : DESIGNER_ROLES);
        ManagementCommissionDetailResponse response = getManagementCommissionDetailUseCase.execute(
                id, callerId, isPrivileged, isPlainStaff(authentication));
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Approve commission request and open payment",
            description = "Approves a customer artwork design request in PENDING_REVIEW state, locks assigned staff, sets quote expiration (+72h), initializes a SePay VietQR payment session, and transitions state to PENDING_PAYMENT.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Commission approved successfully and payment opened",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApproveCommissionResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Invalid commission identifier (e.g. id <= 0)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not STAFF/MANAGER/ADMIN, or ticket is locked by another staff member",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict - Commission request is not in PENDING_REVIEW status",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    public ResponseEntity<ApiResponse<ApproveCommissionResponse>> approveCommission(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id
    ) {
        Long callerStaffId = requireEmployeeId(authentication, MANAGEMENT_ROLES);
        boolean isPrivileged = isManagerOrAdmin(authentication);
        ApproveCommissionResponse response = approveCommissionRequestUseCase.execute(id, callerStaffId, isPrivileged);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Assign a paid commission ticket to an internal Designer (CMS-13)",
            description = "Allows assigned staff or manager/admin to assign a PAID commission to an active DESIGNER. Sets sla_due_at (+72h) and transitions status to IN_PROGRESS.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Commission successfully assigned to designer",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - Validation failure or target employee is not an active designer",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not STAFF/MANAGER/ADMIN, or ticket is locked by another staff member",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict - Commission request is not in PAID status",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PostMapping("/{id}/assign")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    public ResponseEntity<ApiResponse<AssignCommissionResponse>> assignCommission(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody AssignCommissionRequest request
    ) {
        Long callerStaffId = requireEmployeeId(authentication, MANAGEMENT_ROLES);
        boolean isPrivileged = isManagerOrAdmin(authentication);
        AssignCommissionResponse response = assignCommissionToDesignerUseCase.execute(id, request, callerStaffId, isPrivileged);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Reject an initial commission request (CMS-08)",
            description = "Allows assigned staff or manager/admin to reject an unfeasible or inappropriate commission request in PENDING_REVIEW status, providing a mandatory rejection reason and transitioning status to CANCELLED.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Commission request successfully rejected and cancelled",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - Validation failure (blank rejection reason or invalid ID)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not STAFF/MANAGER/ADMIN, or ticket is locked by another staff member",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict - Commission request is not in PENDING_REVIEW status",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    public ResponseEntity<ApiResponse<RejectCommissionResponse>> rejectCommission(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody RejectCommissionRequest request
    ) {
        Long callerStaffId = requireEmployeeId(authentication, MANAGEMENT_ROLES);
        boolean isPrivileged = isManagerOrAdmin(authentication);
        RejectCommissionResponse response = rejectCommissionRequestUseCase.execute(id, request, callerStaffId, isPrivileged);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Upload graphic commission draft submission (CMS-15)",
            description = "Allows the assigned DESIGNER to submit an artwork draft version (COMMISSION_SUBMISSION) using an image uploaded via MED-01 (purpose COMMISSION_DRAFT). Transitions commission status from IN_PROGRESS or INTERNAL_REVISION_REQUIRED to INTERNAL_REVIEW.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "201",
                    description = "Draft submission created and commission transitioned to INTERNAL_REVIEW",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - Validation failure (blank imageUrl, invalid ID, or unauthorized MED-01 URL domain)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller does not have DESIGNER role or is not the assigned designer for this commission",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict - Commission request is not in IN_PROGRESS or INTERNAL_REVISION_REQUIRED status",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PostMapping("/{id}/drafts")
    @PreAuthorize("hasRole('DESIGNER')")
    public ResponseEntity<ApiResponse<UploadCommissionDraftResponse>> uploadCommissionDraft(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody UploadCommissionDraftRequest request
    ) {
        Long designerId = requireEmployeeId(authentication, DESIGNER_ROLES);
        UploadCommissionDraftResponse response = uploadCommissionDraftUseCase.execute(id, request, designerId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    @Operation(
            summary = "Reject designer draft internally (CMS-16)",
            description = "Allows assigned staff (or manager/admin) to reject a designer's draft internally during INTERNAL_REVIEW. Marks the draft STAFF_REJECTED, consumes 0 customer revision quota, and transitions the commission to INTERNAL_REVISION_REQUIRED.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Draft rejected internally and commission transitioned to INTERNAL_REVISION_REQUIRED",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ApiResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - Validation failure (blank reviewNote or non-positive IDs)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller lacks STAFF/MANAGER/ADMIN role or ticket is locked by another staff member",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request or pending draft submission not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict - Commission is not in INTERNAL_REVIEW status or submission is not PENDING_STAFF_REVIEW",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PostMapping("/{id}/reviews")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    public ResponseEntity<ApiResponse<RejectCommissionDraftResponse>> rejectCommissionDraft(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody RejectCommissionDraftRequest request
    ) {
        Long callerStaffId = requireEmployeeId(authentication, MANAGEMENT_ROLES);
        boolean isPrivileged = isManagerOrAdmin(authentication);
        RejectCommissionDraftResponse response = rejectCommissionDraftUseCase.execute(id, request, callerStaffId, isPrivileged);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Approve draft and post Deliverable Card to customer chat (CMS-17)",
            description = "Allows the assigned STAFF (or MANAGER/ADMIN override) to approve the Designer's latest draft pending staff review. Marks the draft STAFF_APPROVED, inserts a DELIVERABLE_CARD message into the commission chat, sets auto_complete_at to now + 7 days and transitions the commission from INTERNAL_REVIEW to PREVIEW_DELIVERED.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "201",
                    description = "Draft approved and Deliverable Card posted; commission transitioned to PREVIEW_DELIVERED",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = PostDeliverableCardResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request - Invalid commission ID",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized - Missing or expired bearer token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden - Caller role is not STAFF/MANAGER/ADMIN, or ticket is locked by another staff member",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Commission request not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict - Commission is not in INTERNAL_REVIEW status or has no draft pending staff review",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PostMapping("/{id}/deliverable-card")
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    public ResponseEntity<ApiResponse<PostDeliverableCardResponse>> postDeliverableCard(
            Authentication authentication,
            @Parameter(description = "Unique commission request identifier", example = "105")
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id
    ) {
        Long callerStaffId = requireEmployeeId(authentication, MANAGEMENT_ROLES);
        boolean isPrivileged = isManagerOrAdmin(authentication);
        PostDeliverableCardResponse response = postDeliverableCardUseCase.execute(id, callerStaffId, isPrivileged);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    private Long requireEmployeeId(Authentication authentication, Set<String> allowedRoles) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AuthenticationCredentialsNotFoundException("Authentication is required.");
        }
        return internalEmployeeAccessService.requireActiveEmployeeId(authentication.getName(), allowedRoles);
    }

    private boolean hasPrivilegedManagementRole(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_STAFF")
                            || a.getAuthority().equals("ROLE_MANAGER")
                            || a.getAuthority().equals("ROLE_ADMIN"));
    }

    /** STAFF without MANAGER/ADMIN: limited to unclaimed commissions and those assigned to them. */
    private boolean isPlainStaff(Authentication authentication) {
        return authentication != null
                && authentication.getAuthorities() != null
                && authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_STAFF"))
                && !isManagerOrAdmin(authentication);
    }

    /** The caller's employee id when they are plain staff, otherwise {@code null} (no visibility limit). */
    private Long plainStaffId(Authentication authentication) {
        return isPlainStaff(authentication) ? requireEmployeeId(authentication, Set.of("STAFF")) : null;
    }

    private boolean isManagerOrAdmin(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")
                            || a.getAuthority().equals("ROLE_MANAGER"));
    }
}
