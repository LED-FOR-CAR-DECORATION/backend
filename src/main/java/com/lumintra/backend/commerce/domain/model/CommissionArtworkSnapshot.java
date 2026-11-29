package com.lumintra.backend.commerce.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/** PERF-07: artwork a customer accepted on a completed commission, with a ready-to-view image URL. */
public record CommissionArtworkSnapshot(
        Long commissionId,
        Long submissionId,
        String title,
        String targetMatrixDimensions,
        String imageUrl,
        BigDecimal totalPrice,
        Instant completedAt
) {}
