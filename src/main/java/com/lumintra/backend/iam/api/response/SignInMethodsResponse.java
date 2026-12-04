package com.lumintra.backend.iam.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "How the authenticated account can sign in")
public record SignInMethodsResponse(
        @Schema(description = "Whether a password is set", example = "true") boolean hasPassword,
        @Schema(description = "Whether a Google account is linked", example = "false") boolean googleLinked) {}
