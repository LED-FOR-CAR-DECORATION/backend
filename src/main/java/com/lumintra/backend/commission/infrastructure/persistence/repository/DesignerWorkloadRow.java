package com.lumintra.backend.commission.infrastructure.persistence.repository;

/** How many unfinished commissions a designer has. */
public record DesignerWorkloadRow(Long designerId, long activeCommissions) {}
