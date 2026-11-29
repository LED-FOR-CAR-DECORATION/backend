package com.lumintra.backend.store.infrastructure.persistence.repository;

import java.math.BigDecimal;

/** PERF-09: price bounds and product count (JPQL projection). */
public record ProductPriceRangeRow(BigDecimal minPrice, BigDecimal maxPrice, Long total) {}
