package com.lumintra.backend.iam.api.controller;

import com.lumintra.backend.iam.api.request.GoogleLoginRequest;
import com.lumintra.backend.iam.api.response.SignInMethodsResponse;
import com.lumintra.backend.iam.application.GetSignInMethodsUseCase;
import com.lumintra.backend.iam.application.LinkGoogleAccountUseCase;
import com.lumintra.backend.iam.application.UnlinkGoogleAccountUseCase;
import com.lumintra.backend.shared.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "User Profile", description = "Authenticated account profile")
public class SignInMethodController {

    private final GetSignInMethodsUseCase getSignInMethodsUseCase;
    private final LinkGoogleAccountUseCase linkGoogleAccountUseCase;
    private final UnlinkGoogleAccountUseCase unlinkGoogleAccountUseCase;

    @GetMapping("/sign-in-methods")
    @Operation(summary = "Get how the current account can sign in")
    public ResponseEntity<ApiResponse<SignInMethodsResponse>> get(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(getSignInMethodsUseCase.execute(authentication.getName())));
    }

    @PutMapping("/google-link")
    @Operation(summary = "Link the Google account with the same email")
    public ResponseEntity<ApiResponse<SignInMethodsResponse>> link(
            Authentication authentication, @Valid @RequestBody GoogleLoginRequest request) {
        return ResponseEntity.ok(
                ApiResponse.success(linkGoogleAccountUseCase.execute(authentication.getName(), request)));
    }

    @DeleteMapping("/google-link")
    @Operation(summary = "Unlink Google and turn Google sign-in off for this account")
    public ResponseEntity<ApiResponse<SignInMethodsResponse>> unlink(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(unlinkGoogleAccountUseCase.execute(authentication.getName())));
    }
}
