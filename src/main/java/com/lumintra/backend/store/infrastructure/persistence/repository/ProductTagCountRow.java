package com.lumintra.backend.store.infrastructure.persistence.repository;

/** PERF-09: product count per tag (JPQL projection). */
public record ProductTagCountRow(String name, Long total) {}
