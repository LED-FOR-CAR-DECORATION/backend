package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.domain.model.ProductStatus;

/** PERF-15: product count per status (JPQL projection). */
public record ProductStatusCountRow(ProductStatus status, Long total) {}
