package com.lumintra.backend.store.infrastructure.persistence.repository;

/** How many reviews of a product gave this many stars. */
public record ProductRatingCountRow(int rating, long count) {}
