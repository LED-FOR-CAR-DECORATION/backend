package com.lumintra.backend.store.api.controller;

import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import com.lumintra.backend.shared.response.ApiResponse;
import com.lumintra.backend.shared.response.PaginationMeta;
import com.lumintra.backend.store.api.request.SaveProductReviewRequest;
import com.lumintra.backend.store.api.response.MyProductReviewResponse;
import com.lumintra.backend.store.api.response.ProductReviewResponse;
import com.lumintra.backend.store.api.response.ProductReviewsResponse;
import com.lumintra.backend.store.application.ListProductReviewsUseCase;
import com.lumintra.backend.store.application.ManageMyProductReviewUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/store/products/{id}/reviews")
@RequiredArgsConstructor
@Tag(name = "Product Reviews", description = "Ratings and comments from customers who bought the product")
public class ProductReviewController {

    private final ListProductReviewsUseCase listUseCase;
    private final ManageMyProductReviewUseCase myReviewUseCase;

    @GetMapping
    @Operation(summary = "Rating summary and reviews of a product", description = "Public. Newest review first.")
    public ResponseEntity<ApiResponse<ProductReviewsResponse>> list(
            @PathVariable @Positive(message = "id must be greater than 0") Long id,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page must be greater than or equal to 0") int page,
            @RequestParam(defaultValue = "5") @Min(value = 1, message = "size must be at least 1")
            @Max(value = 50, message = "size must not exceed 50") int size) {
        ListProductReviewsUseCase.Result result = listUseCase.execute(id, page, size);
        return ResponseEntity.ok(ApiResponse.success(result.data(), PaginationMeta.from(result.page())));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "The current customer's review and whether they may write one",
            security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<MyProductReviewResponse>> mine(
            Authentication authentication,
            @PathVariable @Positive(message = "id must be greater than 0") Long id) {
        return ResponseEntity.ok(ApiResponse.success(myReviewUseCase.get(customerId(authentication), id)));
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Create or replace the current customer's review",
            description = "The first review needs a COMPLETED order with this product; otherwise 403 PRODUCT_NOT_PURCHASED.",
            security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<ProductReviewResponse>> save(
            Authentication authentication,
            @PathVariable @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody SaveProductReviewRequest request) {
        return ResponseEntity.ok(ApiResponse.success(myReviewUseCase.save(customerId(authentication), id, request)));
    }

    @DeleteMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Delete the current customer's review", security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<Void> delete(
            Authentication authentication,
            @PathVariable @Positive(message = "id must be greater than 0") Long id) {
        myReviewUseCase.delete(customerId(authentication), id);
        return ResponseEntity.noContent().build();
    }

    private static Long customerId(Authentication authentication) {
        try {
            return Long.parseLong(authentication.getName());
        } catch (NumberFormatException ex) {
            throw new InvalidCredentialsException("Invalid authenticated user identifier.");
        }
    }
}
