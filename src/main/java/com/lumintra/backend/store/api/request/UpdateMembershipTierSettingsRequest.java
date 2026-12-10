package com.lumintra.backend.store.api.request;

import com.lumintra.backend.store.domain.model.MemberTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateMembershipTierSettingsRequest(@NotEmpty @Size(max = 4) List<@Valid @NotNull Item> tiers) {

    public record Item(
            @NotNull MemberTier tier,
            @NotBlank @Size(max = 40) String displayName,
            @NotNull MemberTier frameStyle) {
        public Item {
            displayName = displayName == null ? null : displayName.strip();
        }
    }
}
