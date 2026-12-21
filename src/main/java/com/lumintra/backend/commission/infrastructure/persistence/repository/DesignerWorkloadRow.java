package com.lumintra.backend.commission.infrastructure.persistence.repository;

/** How many commissions a designer has in the statuses asked for. */
public record DesignerWorkloadRow(Long designerId, long commissions) {}
