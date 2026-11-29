package com.lumintra.backend.commerce.infrastructure.persistence.repository;

import com.lumintra.backend.commerce.domain.model.OrderStatus;

/** PERF-02: number of orders per status. */
public record OrderStatusCountRow(OrderStatus status, Long total) {}
