package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.api.response.OrderStatusCountsResponse;
import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderStatusCountRow;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PERF-02: staff order tabs/badges. One grouped query instead of the client downloading every order of every
 * status just to count them. Same scope as the staff order list (orders with an order_delivery record).
 */
@Service
@RequiredArgsConstructor
public class CountStaffOrdersByStatusUseCase {

    private static final Set<String> ALLOWED_ROLES = Set.of("STAFF", "MANAGER", "ADMIN");

    private final InternalEmployeeAccessService internalEmployeeAccessService;
    private final OrderRepository orderRepository;

    /** @return every {@link OrderStatus} in declaration order, 0 when no order has it */
    @Transactional(readOnly = true)
    public OrderStatusCountsResponse execute(String authenticatedSubject) {
        internalEmployeeAccessService.requireActiveEmployeeAccountId(authenticatedSubject, ALLOWED_ROLES);

        Map<OrderStatus, Long> totals = new EnumMap<>(OrderStatus.class);
        for (OrderStatusCountRow row : orderRepository.countStaffFulfillmentOrdersByStatus()) {
            if (row.status() != null && row.total() != null) {
                totals.put(row.status(), row.total());
            }
        }
        List<OrderStatusCountsResponse.StatusCount> counts = Arrays.stream(OrderStatus.values())
                .map(status -> new OrderStatusCountsResponse.StatusCount(status, totals.getOrDefault(status, 0L)))
                .toList();
        long total = counts.stream().mapToLong(OrderStatusCountsResponse.StatusCount::count).sum();
        return new OrderStatusCountsResponse(total, counts);
    }
}
