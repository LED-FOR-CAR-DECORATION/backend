package com.lumintra.backend.commerce.api.controller;

import com.lumintra.backend.commerce.api.request.DispatchOrderRequest;
import com.lumintra.backend.commerce.api.request.InspectReturnedOrderRequest;
import com.lumintra.backend.commerce.api.request.StaffOrderFilterRequest;
import com.lumintra.backend.commerce.api.request.UpdateStaffOrderDeliveryAddressRequest;
import com.lumintra.backend.commerce.api.request.UpdateStaffOrderStatusRequest;
import com.lumintra.backend.commerce.api.response.DispatchOrderResponse;
import com.lumintra.backend.commerce.api.response.InspectReturnedOrderResponse;
import com.lumintra.backend.commerce.api.response.OrderFulfillmentOptionsResponse;
import com.lumintra.backend.commerce.api.response.OrderStatusCountsResponse;
import com.lumintra.backend.commerce.api.response.StaffOrderDetailResponse;
import com.lumintra.backend.commerce.api.response.StaffOrderListResponse;
import com.lumintra.backend.commerce.api.response.StaffOrderStatusResponse;
import com.lumintra.backend.commerce.application.CountStaffOrdersByStatusUseCase;
import com.lumintra.backend.commerce.application.DispatchOrderUseCase;
import com.lumintra.backend.commerce.application.GetOrderFulfillmentOptionsUseCase;
import com.lumintra.backend.commerce.application.GetStaffOrderDetailUseCase;
import com.lumintra.backend.commerce.application.InspectReturnedOrderUseCase;
import com.lumintra.backend.commerce.application.ListStaffOrdersUseCase;
import com.lumintra.backend.commerce.application.UpdateStaffOrderDeliveryAddressUseCase;
import com.lumintra.backend.commerce.application.UpdateStaffOrderStatusUseCase;
import com.lumintra.backend.shared.exception.ErrorResponse;
import com.lumintra.backend.shared.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(
        name = "Staff Order Fulfillment",
        description = "Endpoints for staff, managers, and admins to inspect and fulfill physical LED orders"
)
@RestController
@RequestMapping("/api/management/staff/orders")
@RequiredArgsConstructor
public class StaffOrderController {

    private final ListStaffOrdersUseCase listStaffOrdersUseCase;
    private final GetStaffOrderDetailUseCase getStaffOrderDetailUseCase;
    private final UpdateStaffOrderStatusUseCase updateStaffOrderStatusUseCase;
    private final UpdateStaffOrderDeliveryAddressUseCase updateStaffOrderDeliveryAddressUseCase;
    private final InspectReturnedOrderUseCase inspectReturnedOrderUseCase;
    private final DispatchOrderUseCase dispatchOrderUseCase;
    private final CountStaffOrdersByStatusUseCase countStaffOrdersByStatusUseCase;
    private final GetOrderFulfillmentOptionsUseCase getOrderFulfillmentOptionsUseCase;

    @Operation(
            summary = "List staff order fulfillment queue",
            description = "Retrieves a paginated queue of physical LED fulfillment orders (requiring an order_delivery record), sorted by createdAt descending. Defaults to status in (PROCESSING, PARTIALLY_FULFILLED) when status filter is omitted, and supports filtering by order status, latest payment status, and delivery status."
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Paginated fulfillment queue retrieved successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: invalid pagination or status filter enum",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Validation Failed",
                                    value = """
                                            {
                                              "code": "VALIDATION_FAILED",
                                              "message": "Invalid request parameter",
                                              "status": 400,
                                              "timestamp": "2026-11-12T06:00:00Z",
                                              "traceId": "trace-12345",
                                              "details": [
                                                {
                                                  "field": "status",
                                                  "message": "Invalid parameter value"
                                                }
                                              ]
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an active internal STAFF, MANAGER, or ADMIN account",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping
    public ResponseEntity<ApiResponse<List<StaffOrderListResponse.StaffOrderSummaryItem>>> listOrders(
            Authentication authentication,
            @Valid @ModelAttribute StaffOrderFilterRequest request) {
        String subject = extractAuthenticatedSubject(authentication);
        StaffOrderListResponse result = listStaffOrdersUseCase.execute(subject, request);
        return ResponseEntity.ok(ApiResponse.success(result.items(), result.meta()));
    }

    @Operation(
            summary = "Count staff orders by status",
            description = "Returns the number of physical fulfillment orders (orders with an order_delivery record, same scope as the list) for every order status, including statuses with 0 orders."
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Counts retrieved successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Forbidden: caller is not an active internal STAFF, MANAGER, or ADMIN account",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping("/status-counts")
    public ResponseEntity<ApiResponse<OrderStatusCountsResponse>> countOrdersByStatus(Authentication authentication) {
        String subject = extractAuthenticatedSubject(authentication);
        return ResponseEntity.ok(ApiResponse.success(countStaffOrdersByStatusUseCase.execute(subject)));
    }

    @Operation(
            summary = "View order fulfillment detail",
            description = "Retrieves detailed fulfillment information for any order by ID, including IAM customer contact summary, snapshotted delivery address/tracking, purchased line items, and payment reconciliation summary (excluding customer VietQR retry fields)."
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Order detail retrieved successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: invalid or non-positive order id path parameter",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Validation Failed",
                                    value = """
                                            {
                                              "code": "VALIDATION_FAILED",
                                              "message": "Invalid request parameter",
                                              "status": 400,
                                              "timestamp": "2026-11-12T06:00:00Z",
                                              "traceId": "trace-12345",
                                              "details": [
                                                {
                                                  "field": "id",
                                                  "message": "id must be greater than 0"
                                                }
                                              ]
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an active internal STAFF, MANAGER, or ADMIN account",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Not Found: order does not exist",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Order Not Found",
                                    value = """
                                            {
                                              "code": "ORDER_NOT_FOUND",
                                              "message": "Order not found.",
                                              "status": 404,
                                              "timestamp": "2026-11-12T06:00:00Z",
                                              "traceId": "trace-12345",
                                              "details": []
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<StaffOrderDetailResponse>> getOrderDetail(
            Authentication authentication,
            @Parameter(description = "Numeric purchase order identifier", example = "102")
            @PathVariable @Positive(message = "id must be greater than 0") Long id) {
        String subject = extractAuthenticatedSubject(authentication);
        StaffOrderDetailResponse response = getStaffOrderDetailUseCase.execute(subject, id);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Get device-linking options of an order",
            description = "For each order line carrying LED hardware: required and linked unit counts, allowed LED models, linked devices, and IN_STOCK candidates of those models (capped per model, with the uncapped in-stock total)."
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Fulfillment options retrieved successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Forbidden: caller is not an active internal STAFF, MANAGER, or ADMIN account",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Not Found: order does not exist",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @GetMapping("/{id}/fulfillment-options")
    public ResponseEntity<ApiResponse<OrderFulfillmentOptionsResponse>> getFulfillmentOptions(
            Authentication authentication,
            @Parameter(description = "Numeric purchase order identifier", example = "102")
            @PathVariable @Positive(message = "id must be greater than 0") Long id) {
        String subject = extractAuthenticatedSubject(authentication);
        return ResponseEntity.ok(ApiResponse.success(getOrderFulfillmentOptionsUseCase.execute(subject, id)));
    }

    @Operation(
            summary = "Update order fulfillment status",
            description = "Manually transitions an order across staff-permitted lifecycle transitions: PENDING_PAYMENT -> CANCELED (accepts CANCELLED alias and restores LED hardware stocks), DELIVERY_FAILED -> PROCESSING (when redelivery attempts remain, max 2 redeliveries), and DELIVERY_FAILED -> REFUNDED (restores LED stocks, releases linked LED instances back to IN_STOCK, revokes owned characters, and marks delivery RETURNED)."
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Order status transitioned successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: invalid path id, malformed JSON, or unsupported target status",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Validation Failed",
                                    value = """
                                            {
                                              "code": "VALIDATION_FAILED",
                                              "message": "Invalid request payload",
                                              "status": 400,
                                              "timestamp": "2026-11-12T06:55:00Z",
                                              "traceId": "trace-12345",
                                              "details": [
                                                {
                                                  "field": "status",
                                                  "message": "status must be one of PROCESSING, CANCELED, or CANCELLED"
                                                }
                                              ]
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an active internal STAFF, MANAGER, or ADMIN account",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Not Found: order does not exist",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict: order status cannot transition from its current state to the requested target state",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "Invalid Status Transition",
                                    value = """
                                            {
                                              "code": "INVALID_ORDER_STATUS_TRANSITION",
                                              "message": "Cannot transition order status from PROCESSING to COMPLETED.",
                                              "status": 409,
                                              "timestamp": "2026-11-12T06:55:00Z",
                                              "traceId": "trace-12345",
                                              "details": []
                                            }
                                            """
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<StaffOrderStatusResponse>> updateOrderStatus(
            Authentication authentication,
            @Parameter(description = "Numeric purchase order identifier", example = "102")
            @PathVariable @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody UpdateStaffOrderStatusRequest request) {
        String subject = extractAuthenticatedSubject(authentication);
        StaffOrderStatusResponse response = updateStaffOrderStatusUseCase.execute(subject, id, request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @PostMapping("/{id}/return-inspection")
    @Operation(
            summary = "Confirm return inspection of a failed delivery order",
            description = "Inspects physical LED hardware returned from a DELIVERY_FAILED order before redelivery or refund. Damaged LED instances are marked DECOMMISSIONED and automatically unlinked from the order so replacement units can be linked; intact units remain in RETURNED status."
    )
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<ApiResponse<InspectReturnedOrderResponse>> inspectReturnedOrder(
            Authentication authentication,
            @Parameter(description = "Numeric purchase order identifier", example = "104")
            @PathVariable @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody(required = false) InspectReturnedOrderRequest request) {
        String subject = extractAuthenticatedSubject(authentication);
        InspectReturnedOrderResponse response = inspectReturnedOrderUseCase.execute(subject, id, request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @PatchMapping("/{id}/delivery-address")
    @Operation(
            summary = "Update order delivery contact and address",
            description = "Allows staff to update recipient name, phone number, street address, and optional WGS84 coordinates for orders in PENDING_PAYMENT, PROCESSING, PARTIALLY_FULFILLED, or DELIVERY_FAILED status without an active shipment."
    )
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<ApiResponse<StaffOrderDetailResponse.DeliveryDetail>> updateDeliveryAddress(
            Authentication authentication,
            @Parameter(description = "Numeric purchase order identifier", example = "102")
            @PathVariable @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody UpdateStaffOrderDeliveryAddressRequest request) {
        String subject = extractAuthenticatedSubject(authentication);
        StaffOrderDetailResponse.DeliveryDetail response =
                updateStaffOrderDeliveryAddressUseCase.execute(subject, id, request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(
            summary = "Dispatch physical order to AhaMove",
            description = "Dispatches an eligible PROCESSING or PARTIALLY_FULFILLED physical order to AhaMove, saves tracking metadata on order_delivery (ASSIGNED), and transitions order status to SHIPPING."
    )
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Order dispatched to AhaMove successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Bad Request: invalid path id, malformed JSON, invalid dispatch fields, or AhaMove 400 validation error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Unauthorized: missing, expired, or invalid JWT authentication token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Forbidden: caller is not an active internal STAFF, MANAGER, or ADMIN account",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "Not Found: order does not exist or AhaMove service was not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "406",
                    description = "Not Acceptable: rejected by AhaMove business rules (e.g., NOT_ENOUGH_CREDIT, INVALID_DELIVERY_AREA, INVALID_SERVICE_HOUR)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "Conflict: order status/delivery is not eligible for dispatch or duplicate tracking conflict",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "500",
                    description = "Internal server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "503",
                    description = "Service Unavailable: AhaMove partner credentials/config missing or AhaMove service unavailable",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @PreAuthorize("hasAnyRole('STAFF', 'MANAGER', 'ADMIN')")
    @PostMapping("/{id}/dispatch")
    public ResponseEntity<ApiResponse<DispatchOrderResponse>> dispatchOrder(
            Authentication authentication,
            @Parameter(description = "Numeric purchase order identifier", example = "102")
            @PathVariable @Positive(message = "id must be greater than 0") Long id,
            @Valid @RequestBody DispatchOrderRequest request) {
        String subject = extractAuthenticatedSubject(authentication);
        DispatchOrderResponse response = dispatchOrderUseCase.execute(subject, id, request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    private String extractAuthenticatedSubject(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException("Authentication is required.");
        }
        return authentication.getName();
    }
}
