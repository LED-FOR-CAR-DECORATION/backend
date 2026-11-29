package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.domain.model.ProductType;

/** PERF-09: product count per type (JPQL projection). */
public record ProductTypeCountRow(ProductType productType, Long total) {}
