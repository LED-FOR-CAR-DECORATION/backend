package com.lumintra.backend.commerce.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Schema(description = "Request payload for staff to confirm return inspection of a DELIVERY_FAILED order before redelivery or refund")
public record InspectReturnedOrderRequest(
        @Schema(
                description = "IDs of linked LED instances found damaged during return inspection. Damaged instances are marked DECOMMISSIONED and automatically unlinked from the order; remaining linked instances stay in RETURNED status.",
                example = "[15]",
                nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED
        )
        List<@Positive(message = "damagedInstanceIds entries must be greater than 0") Long> damagedInstanceIds,

        @Schema(
                description = "Optional staff note describing the physical condition of returned goods",
                example = "1 đèn LED bị vỡ màn hình trong quá trình vận chuyển, cần thay thiết bị mới trước khi giao lại",
                maxLength = 500,
                nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED
        )
        @Size(max = 500, message = "note must not exceed 500 characters")
        String note
) {
    public Set<Long> normalizedDamagedInstanceIds() {
        if (damagedInstanceIds == null || damagedInstanceIds.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long id : damagedInstanceIds) {
            if (id != null) {
                unique.add(id);
            }
        }
        return unique;
    }

    public String normalizedNote() {
        if (note == null || note.isBlank()) {
            return null;
        }
        return note.trim();
    }
}
