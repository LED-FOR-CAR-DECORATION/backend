package com.lumintra.backend.commerce.application;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderStatusCountRow;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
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
    public Map<OrderStatus, Long> execute(String authenticatedSubject) {
        internalEmployeeAccessService.requireActiveEmployeeAccountId(authenticatedSubject, ALLOWED_ROLES);

        Map<OrderStatus, Long> counts = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status, 0L);
        }
        for (OrderStatusCountRow row : orderRepository.countStaffFulfillmentOrdersByStatus()) {
            if (row.status() != null && row.total() != null) {
                counts.put(row.status(), row.total());
            }
        }
        return counts;
    }
}
