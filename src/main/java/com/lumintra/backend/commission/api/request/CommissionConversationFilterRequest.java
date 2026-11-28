package com.lumintra.backend.commission.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * PERF-03: query parameters for the chat conversation list (inbox). Conversations are commissions whose chat is
 * readable (active chat statuses + COMPLETED), most recently updated first.
 */
@Schema(description = "Query parameters for listing commission chat conversations (inbox)")
public record CommissionConversationFilterRequest(
        @Schema(description = "Internal staff only: true = only conversations assigned to the caller", example = "false",
                nullable = true)
        Boolean assigned,

        @Schema(description = "Zero-based page index (0 to 1000000)", example = "0", defaultValue = "0")
        @Min(value = 0, message = "page must be greater than or equal to 0")
        @Max(value = 1_000_000, message = "page must not exceed 1000000")
        Integer page,

        @Schema(description = "Page size (1 to 100)", example = "50", defaultValue = "50")
        @Min(value = 1, message = "size must be at least 1")
        @Max(value = 100, message = "size must not exceed 100")
        Integer size
) {
    public CommissionConversationFilterRequest {
        page = (page != null) ? page : 0;
        size = (size != null) ? size : 50;
    }

    public CommissionConversationFilterRequest() {
        this(null, 0, 50);
    }

    public boolean assignedOnly() {
        return Boolean.TRUE.equals(assigned);
    }

    public Pageable toPageable() {
        Sort sort = Sort.by(Sort.Direction.DESC, "updatedAt").and(Sort.by(Sort.Direction.DESC, "commissionId"));
        return PageRequest.of(page, size, sort);
    }
}
