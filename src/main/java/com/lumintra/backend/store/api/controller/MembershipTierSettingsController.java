package com.lumintra.backend.store.api.controller;

import com.lumintra.backend.shared.response.ApiResponse;
import com.lumintra.backend.store.api.request.UpdateMembershipTierSettingsRequest;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.application.MembershipTierSettingsService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class MembershipTierSettingsController {
    private final MembershipTierSettingsService service;

    /** Public: customer pages need the names and frames to draw member avatars. */
    @GetMapping("/api/store/membership-tiers")
    @Operation(summary = "List membership tier names and frames")
    public ApiResponse<List<MembershipTierSettingResponse>> list() {
        return ApiResponse.success(service.list());
    }

    @PutMapping("/api/management/admin/store/membership-tiers")
    @PreAuthorize("hasRole('MANAGER')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Update membership tier names and frames")
    public ApiResponse<List<MembershipTierSettingResponse>> update(
            @Valid @RequestBody UpdateMembershipTierSettingsRequest request) {
        return ApiResponse.success(service.update(request));
    }
}
