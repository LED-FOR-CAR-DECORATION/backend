package com.lumintra.backend.store.application;

import com.lumintra.backend.shared.exception.store.ProductNotFoundException;
import com.lumintra.backend.store.api.request.UpdateStoreProductStatusRequest;
import com.lumintra.backend.store.api.response.UpdatedStoreProductStatusResponse;
import com.lumintra.backend.store.domain.event.StoreProductUpdatedEvent;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class UpdateStoreProductStatusUseCase {
    private final ProductRepository products;
    private final ApplicationEventPublisher events;

    @Transactional
    public UpdatedStoreProductStatusResponse execute(
            long id, UpdateStoreProductStatusRequest request) {
        var product =
                products.findForManagementUpdate(id)
                        .filter(candidate -> candidate.getStatus() != ProductStatus.DELETED)
                        .orElseThrow(ProductNotFoundException::new);
        var status = request.status().toProductStatus();
        String nextReason =
                status == ProductStatus.REJECTED
                        ? normalizeReason(request.rejectionReason())
                        : (status == ProductStatus.PUBLISHED || status == ProductStatus.UNPUBLISHED)
                                ? null
                                : product.getRejectionReason();
        boolean changed =
                product.getStatus() != status
                        || !Objects.equals(product.getRejectionReason(), nextReason);
        if (changed) {
            product.setStatus(status);
            product.setRejectionReason(nextReason);
            events.publishEvent(new StoreProductUpdatedEvent(id));
        }
        return new UpdatedStoreProductStatusResponse(id, status);
    }

    private static String normalizeReason(String reason) {
        if (reason == null) {
            return null;
        }
        String trimmed = reason.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
