package com.lumintra.backend.store.api.controller;

import com.lumintra.backend.shared.response.ApiResponse;
import com.lumintra.backend.store.api.request.CreateBundleRequest;
import com.lumintra.backend.store.api.response.CreatedBundleResponse;
import com.lumintra.backend.store.application.CreateBundleUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class CreateGói
hội viênController
{
    private final CreateGói hội
    viênUseCase useCase;

    @PostMapping("/api/management/admin/store/Bundles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Create an unpublished Bundle product")
    public ApiResponse<CreatedBundleResponse>

            create(
                    @Valid @RequestBody CreateBundleRequest request) {
        return ApiResponse.success(useCase.execute(request));
    }
}
