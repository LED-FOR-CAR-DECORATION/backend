package com.lumintra.backend.store.api.controller;

import com.lumintra.backend.shared.response.ApiResponse;
import com.lumintra.backend.store.api.request.UpdateMembershipTierSettingsRequest;
import com.lumintra.backend.store.api.response.MembershipTierSettingResponse;
import com.lumintra.backend.store.application.ListMembershipTierSettingsUseCase;
import com.lumintra.backend.store.application.UpdateMembershipTierSettingsUseCase;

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
    private final ListMembershipTierSettingsUseCase listSettings;
    private final UpdateMembershipTierSettingsUseCase updateSettings;

    /** Public: customer pages need the names and frames to draw member avatars. */
    @GetMapping("/api/store/membership-tiers")
    @Operation(summary = "List membership tier names and frames")
    public ApiResponse<List<MembershipTierSettingResponse>> list() {
        return ApiResponse.success(listSettings.execute());
    }

    @PutMapping("/api/management/admin/store/membership-tiers")
    @PreAuthorize("hasRole('MANAGER')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Update membership tier names and frames")
    public ApiResponse<List<MembershipTierSettingResponse>> update(
            @Valid @RequestBody UpdateMembershipTierSettingsRequest request) {
        return ApiResponse.success(updateSettings.execute(request));
    }
}
