package com.lumintra.backend.iam.api.controller;

import com.lumintra.backend.iam.api.request.AddDesignerSkillRequest;
import com.lumintra.backend.iam.api.response.DesignerSkillResponse;
import com.lumintra.backend.iam.application.ManageDesignerSkillsUseCase;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/management/designer/skills")
@RequiredArgsConstructor
@PreAuthorize("hasRole('DESIGNER')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Designer Skills", description = "Skills a designer declares so staff can pick the right person for a commission")
public class DesignerSkillController {

    private final ManageDesignerSkillsUseCase useCase;

    @GetMapping
    @Operation(summary = "List the current designer's skills")
    public ResponseEntity<ApiResponse<List<DesignerSkillResponse>>> list(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(useCase.list(authentication.getName())));
    }

    @PostMapping
    @Operation(
            summary = "Add a skill to the current designer",
            description = "At most 20 skills. Names are compared ignoring case and extra spaces; duplicates return 409.")
    public ResponseEntity<ApiResponse<DesignerSkillResponse>> add(
            Authentication authentication, @Valid @RequestBody AddDesignerSkillRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(useCase.add(authentication.getName(), request)));
    }

    @DeleteMapping("/{skillId}")
    @Operation(summary = "Remove one of the current designer's skills")
    public ResponseEntity<Void> remove(
            Authentication authentication,
            @PathVariable @Positive(message = "skillId must be greater than 0") Long skillId) {
        useCase.remove(authentication.getName(), skillId);
        return ResponseEntity.noContent().build();
    }
}
