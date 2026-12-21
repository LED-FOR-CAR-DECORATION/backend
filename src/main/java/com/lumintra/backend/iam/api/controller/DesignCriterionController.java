package com.lumintra.backend.iam.api.controller;

import com.lumintra.backend.iam.api.request.SaveDesignCriterionRequest;
import com.lumintra.backend.iam.api.request.SetDesignerCriteriaRequest;
import com.lumintra.backend.iam.application.ManageDesignCriteriaUseCase;
import com.lumintra.backend.iam.application.ManageDesignerCriteriaUseCase;
import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.shared.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/management")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Design Criteria", description = "Shared criteria used to match designers to commissions")
public class DesignCriterionController {

    private final ManageDesignCriteriaUseCase catalogue;
    private final ManageDesignerCriteriaUseCase designerCriteria;

    @GetMapping("/design-criteria")
    @PreAuthorize("hasAnyRole('DESIGNER', 'STAFF', 'MANAGER', 'ADMIN')")
    @Operation(summary = "List the shared criteria")
    public ResponseEntity<ApiResponse<List<DesignCriterionSnapshot>>> list() {
        return ResponseEntity.ok(ApiResponse.success(catalogue.list()));
    }

    @PostMapping("/design-criteria")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    @Operation(
            summary = "Add a criterion",
            description = "Names are compared ignoring case and extra spaces. A removed name is brought back with its designers.")
    public ResponseEntity<ApiResponse<DesignCriterionSnapshot>> create(
            @Valid @RequestBody SaveDesignCriterionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(catalogue.create(request.name())));
    }

    @PutMapping("/design-criteria/{criterionId}")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    @Operation(summary = "Rename a criterion")
    public ResponseEntity<ApiResponse<DesignCriterionSnapshot>> rename(
            @PathVariable @Positive(message = "criterionId must be greater than 0") Long criterionId,
            @Valid @RequestBody SaveDesignCriterionRequest request) {
        return ResponseEntity.ok(ApiResponse.success(catalogue.rename(criterionId, request.name())));
    }

    @DeleteMapping("/design-criteria/{criterionId}")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    @Operation(summary = "Remove a criterion", description = "Commissions already matched with it keep its name.")
    public ResponseEntity<Void> remove(
            @PathVariable @Positive(message = "criterionId must be greater than 0") Long criterionId) {
        catalogue.remove(criterionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/designer/criteria")
    @PreAuthorize("hasRole('DESIGNER')")
    @Operation(summary = "List the current designer's criteria")
    public ResponseEntity<ApiResponse<List<DesignCriterionSnapshot>>> listOwn(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(designerCriteria.listOwn(authentication.getName())));
    }

    @PutMapping("/designer/criteria")
    @PreAuthorize("hasRole('DESIGNER')")
    @Operation(summary = "Replace the current designer's criteria")
    public ResponseEntity<ApiResponse<List<DesignCriterionSnapshot>>> replaceOwn(
            Authentication authentication, @Valid @RequestBody SetDesignerCriteriaRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                designerCriteria.replaceOwn(authentication.getName(), request.criterionIds())));
    }

    @PutMapping("/designers/{designerId}/criteria")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    @Operation(summary = "Replace a designer's criteria")
    public ResponseEntity<ApiResponse<List<DesignCriterionSnapshot>>> replaceForDesigner(
            @PathVariable @Positive(message = "designerId must be greater than 0") Long designerId,
            @Valid @RequestBody SetDesignerCriteriaRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                designerCriteria.replaceFor(designerId, request.criterionIds())));
    }
}
