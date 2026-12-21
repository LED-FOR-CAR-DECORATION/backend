package com.lumintra.backend.commerce.infrastructure.persistence;

import com.lumintra.backend.commerce.domain.model.OrderStatus;
import com.lumintra.backend.commerce.domain.service.PurchaseLookupService;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurchaseLookupServiceImpl implements PurchaseLookupService {

    private final OrderItemRepository orderItemRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean hasCompletedPurchase(Long customerId, Long productId) {
        return orderItemRepository.existsByOrder_CustomerIdAndOrder_StatusAndProductId(
                customerId, OrderStatus.COMPLETED, productId);
    }
}
