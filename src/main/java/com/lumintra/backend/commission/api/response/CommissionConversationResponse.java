package com.lumintra.backend.commission.api.response;

import com.lumintra.backend.commission.api.response.CustomerCommissionListResponse.CustomerCommissionSummaryItem;
import com.lumintra.backend.commission.api.response.StaffCommissionQueueResponse.StaffCommissionQueueItem;
import com.lumintra.backend.shared.response.PaginationMeta;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * PERF-03: inbox conversations. Each item carries the commission summary and the latest chat message, so the inbox
 * no longer has to download the full history of every conversation to show its preview.
 */
public final class CommissionConversationResponse {

    private CommissionConversationResponse() {
    }

    @Schema(description = "Customer inbox conversation: commission summary + latest chat message")
    public record CustomerConversationItem(
            @Schema(description = "Commission summary (same shape as GET /api/commissions/my)")
            CustomerCommissionSummaryItem commission,

            @Schema(description = "Latest chat message, null when the room has no message yet", nullable = true)
            CommissionMessageResponse lastMessage
    ) {
    }

    @Schema(description = "Internal inbox conversation: commission queue summary + latest chat message")
    public record StaffConversationItem(
            @Schema(description = "Commission queue summary (same shape as GET /api/management/commissions)")
            StaffCommissionQueueItem commission,

            @Schema(description = "Latest chat message, null when the room has no message yet", nullable = true)
            CommissionMessageResponse lastMessage
    ) {
    }

    public record CustomerConversationList(List<CustomerConversationItem> items, PaginationMeta meta) {
    }

    public record StaffConversationList(List<StaffConversationItem> items, PaginationMeta meta) {
    }
}
