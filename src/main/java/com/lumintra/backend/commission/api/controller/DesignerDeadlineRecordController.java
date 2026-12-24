package com.lumintra.backend.commission.api.controller;

import com.lumintra.backend.commission.api.response.DesignerDeadlineRecordResponse;
import com.lumintra.backend.commission.application.GetDesignerDeadlineRecordUseCase;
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
import java.util.Set;

@RestController
@RequiredArgsConstructor
@Tag(name = "Commission Management", description = "Internal commission workflow actions")
public class DesignerDeadlineRecordController {

    private final GetDesignerDeadlineRecordUseCase getDeadlineRecord;
    private final InternalEmployeeAccessService employeeAccess;

    @GetMapping("/api/management/designer/deadline-record")
    @PreAuthorize("hasRole('DESIGNER')")
    @Operation(
            summary = "Show the current designer's on-time rate and late flags",
            security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<DesignerDeadlineRecordResponse>> getOwn(Authentication authentication) {
        Long designerId = employeeAccess.requireActiveEmployeeId(authentication.getName(), Set.of("DESIGNER"));
        return ResponseEntity.ok(ApiResponse.success(getDeadlineRecord.execute(designerId)));
    }
}
