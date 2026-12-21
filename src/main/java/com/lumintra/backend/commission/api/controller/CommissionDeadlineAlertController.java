package com.lumintra.backend.commission.api.controller;

import com.lumintra.backend.commission.api.response.CommissionDeadlineAlertResponse;
import com.lumintra.backend.commission.application.ListCommissionDeadlineAlertsUseCase;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@Tag(name = "Commission Management", description = "Internal commission workflow actions")
public class CommissionDeadlineAlertController {

    private final ListCommissionDeadlineAlertsUseCase alerts;
    private final InternalEmployeeAccessService employeeAccess;

    @GetMapping("/api/management/commissions/deadline-alerts")
    @PreAuthorize("hasAnyRole('DESIGNER', 'STAFF', 'MANAGER')")
    @Operation(
            summary = "List commissions whose deadline needs the caller's attention",
            description = "DESIGNER: own drawings that are late or due within 24h. STAFF: late commissions assigned to them. "
                    + "MANAGER: every late commission. Most urgent first, at most 50.",
            security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<List<CommissionDeadlineAlertResponse>>> list(Authentication authentication) {
        Instant now = Instant.now();
        String subject = authentication.getName();
        List<CommissionDeadlineAlertResponse> result;
        if (hasRole(authentication, "MANAGER")) {
            employeeAccess.requireActiveEmployeeId(subject, Set.of("MANAGER"));
            result = alerts.forManager(now);
        } else if (hasRole(authentication, "STAFF")) {
            result = alerts.forStaff(employeeAccess.requireActiveEmployeeId(subject, Set.of("STAFF")), now);
        } else {
            result = alerts.forDesigner(employeeAccess.requireActiveEmployeeId(subject, Set.of("DESIGNER")), now);
        }
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
