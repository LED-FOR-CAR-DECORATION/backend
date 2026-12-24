package com.lumintra.backend.commission.infrastructure.persistence.repository;

/** Drawing deadline counts of one designer. */
public record DesignerPunctualityRow(Long designerId, long ratedCommissions, long lateCommissions, long lateFlags) {}
