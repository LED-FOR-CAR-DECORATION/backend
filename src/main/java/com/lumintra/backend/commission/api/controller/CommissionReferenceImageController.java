package com.lumintra.backend.commission.api.controller;

import com.lumintra.backend.commission.application.GetCommissionReferenceImageUseCase;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.media.domain.service.MediaContentReader.ImageContent;
import com.lumintra.backend.shared.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/management/commissions")
@RequiredArgsConstructor
@Tag(name = "Commission Management")
public class CommissionReferenceImageController {

    private final GetCommissionReferenceImageUseCase useCase;
    private final InternalEmployeeAccessService internalEmployeeAccessService;

    @Operation(
            summary = "Download a customer reference image for the studio canvas",
            description = "Returns the image bytes of one attachment. Restricted to the DESIGNER currently assigned to "
                    + "the commission. Served by the API (not a storage URL) so the browser may read its pixels.",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Image bytes (PNG, JPEG, GIF or WebP)"),
            @ApiResponse(responseCode = "400", description = "Unsupported image or not on Lumintra storage",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Caller is not the assigned designer",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Commission or attachment not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @GetMapping("/{id}/attachments/{attachmentId}/content")
    @PreAuthorize("hasRole('DESIGNER')")
    public ResponseEntity<byte[]> getContent(
            Authentication authentication,
            @PathVariable("id") @Positive(message = "id must be greater than 0") Long id,
            @PathVariable("attachmentId") @Positive(message = "attachmentId must be greater than 0") Long attachmentId
    ) {
        Long designerId = internalEmployeeAccessService.requireActiveEmployeeId(
                authentication.getName(), Set.of("DESIGNER"));
        ImageContent image = useCase.execute(id, attachmentId, designerId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore())
                .body(image.bytes());
    }
}
