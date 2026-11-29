package com.lumintra.backend.store.api.controller;

import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import com.lumintra.backend.shared.response.ApiResponse;
import com.lumintra.backend.store.api.response.RecommendedProductResponse;
import com.lumintra.backend.store.application.GetBestSellingProductsUseCase;
import com.lumintra.backend.store.application.GetCartRecommendationsUseCase;
import com.lumintra.backend.store.application.GetNewLedArrivalsUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Store Recommendations", description = "Public and personalized storefront recommendation endpoints")
@Validated
@RestController
@RequestMapping("/api/store/products")
@RequiredArgsConstructor
public class StoreRecommendationController {

    private final GetBestSellingProductsUseCase getBestSellingProductsUseCase;
    private final GetNewLedArrivalsUseCase getNewLedArrivalsUseCase;
    private final GetCartRecommendationsUseCase getCartRecommendationsUseCase;

    @Operation(
            summary = "Top best-selling published products",
            description = "Returns the top published store products ranked by total valid units sold, falling back to newest published products when fewer than limit have sales."
    )
    @GetMapping("/best-sellers")
    public ResponseEntity<ApiResponse<List<RecommendedProductResponse>>> getBestSellers(
            @Parameter(description = "Maximum number of best-selling products to return (1-20)", example = "8")
            @RequestParam(name = "limit", defaultValue = "8")
            @Min(1) @Max(20) Integer limit) {
        return ResponseEntity.ok(ApiResponse.success(getBestSellingProductsUseCase.execute(limit)));
    }

    @Operation(
            summary = "Newly stocked / newly created LED models",
            description = "Returns published LED products ordered by latest in-stock inventory arrival timestamp (and creation date), including specifications and current stock."
    )
    @GetMapping("/new-led-arrivals")
    public ResponseEntity<ApiResponse<List<RecommendedProductResponse>>> getNewLedArrivals(
            @Parameter(description = "Maximum number of newly arrived LED products to return (1-10)", example = "5")
            @RequestParam(name = "limit", defaultValue = "5")
            @Min(1) @Max(10) Integer limit) {
        return ResponseEntity.ok(ApiResponse.success(getNewLedArrivalsUseCase.execute(limit)));
    }

    @Operation(
            summary = "Personalized cart product recommendations",
            description = "Returns personalized recommendations for the authenticated customer's shopping cart based on purchase history, owned characters/devices/subscriptions, and current cart items. Requires CUSTOMER authentication."
    )
    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/recommendations/cart")
    public ResponseEntity<ApiResponse<List<RecommendedProductResponse>>> getCartRecommendations(
            @Parameter(description = "Optional product IDs currently visible in the customer's cart", example = "1,4")
            @RequestParam(name = "cartProductIds", required = false) List<Long> cartProductIds,
            @Parameter(description = "Maximum number of recommended products to return (1-12)", example = "8")
            @RequestParam(name = "limit", defaultValue = "8")
            @Min(1) @Max(12) Integer limit,
            Authentication authentication) {
        Long customerId = extractCustomerId(authentication);
        List<RecommendedProductResponse> items = getCartRecommendationsUseCase.execute(
                customerId,
                cartProductIds,
                limit
        );
        return ResponseEntity.ok(ApiResponse.success(items));
    }

    private Long extractCustomerId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken
                || authentication.getName() == null
                || authentication.getName().isBlank()) {
            throw new InvalidCredentialsException("Authentication is required.");
        }
        try {
            return Long.parseLong(authentication.getName().trim());
        } catch (NumberFormatException ex) {
            throw new InvalidCredentialsException("Invalid authenticated user identifier.");
        }
    }
}
