package com.lumintra.backend.store.application;

import com.lumintra.backend.store.domain.model.MemberTier;

import com.lumintra.backend.shared.exception.store.InvalidSubscriptionDurationException;
import com.lumintra.backend.shared.exception.store.SubscriptionNotFoundException;
import com.lumintra.backend.store.api.request.UpdateSubscriptionRequest;
import com.lumintra.backend.store.api.response.UpdatedSubscriptionResponse;
import com.lumintra.backend.store.domain.event.StoreProductUpdatedEvent;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UpdateSubscriptionUseCase {
    private final ProductRepository products;
    private final SubscriptionDetailRepository subscriptions;
    private final ApplicationEventPublisher events;

    @Transactional
    public UpdatedSubscriptionResponse execute(long id, UpdateSubscriptionRequest request) {
        var detail = subscriptions.findById(id).orElseThrow(SubscriptionNotFoundException::new);
        var product =
                products.findForManagementUpdate(detail.getProductId())
                        .filter(
                                candidate ->
                                        candidate.getProductType() == ProductType.SUBSCRIPTION
                                                && candidate.getStatus() != ProductStatus.DELETED)
                        .orElseThrow(SubscriptionNotFoundException::new);
        if (detail.isLifetime() != (request.durationSeconds() == null)) {
            throw new InvalidSubscriptionDurationException();
        }

        detail.setPlanName(request.planName());
        detail.applyDurationSeconds(request.durationSeconds());
        detail.setMemberTier(request.memberTier());
        detail.setAllAccessCharacters(false);
        if (request.maxCommissionRevisions() != null) {
            detail.setMaxCommissionRevisions(Math.max(0, request.maxCommissionRevisions()));
        }
        if (request.maxMobileProfiles() != null) {
            detail.setMaxMobileProfiles(Math.max(1, request.maxMobileProfiles()));
        }
        if (request.maxDiyDesigns() != null) {
            detail.setMaxDiyDesigns(Math.max(1, request.maxDiyDesigns()));
        }
        detail.setPerksDescription(
                buildPerksDescription(
                        detail.getMaxMobileProfiles(),
                        detail.getMaxDiyDesigns(),
                        detail.getMaxCommissionRevisions()));
        product.setProductName(request.planName());
        product.setBasePrice(request.basePrice());
        product.setDescription(request.description());
        product.setThumbnailUrl(request.thumbnailUrl());
        events.publishEvent(new StoreProductUpdatedEvent(product.getProductId()));

        return new UpdatedSubscriptionResponse(
                detail.getSubscriptionDetailId(),
                product.getProductId(),
                detail.getPlanCode(),
                detail.getPlanName(),
                product.getBasePrice(),
                product.getDescription(),
                product.getThumbnailUrl(),
                detail.isLifetime(),
                detail.getDurationDays(),
                detail.isAllAccessCharacters(),
                detail.getMaxCommissionRevisions(),
                detail.getMaxMobileProfiles(),
                detail.getMaxDiyDesigns(),
                product.getStatus(),
                detail.getCreatedAt(),
                product.getTags().stream().map(TagEntity::getTagId).sorted().toList(),
                detail.getEffectiveDurationSeconds(),
                detail.getMemberTier());
    }

    private String buildPerksDescription(
            int maxMobileProfiles,
            int maxDiyDesigns,
            int maxCommissionRevisions) {
        var parts = new java.util.ArrayList<String>();
        if (maxMobileProfiles > 3) {
            parts.add("Tối đa " + maxMobileProfiles + " mẫu chữ trên ứng dụng điện thoại");
        }
        if (maxDiyDesigns > 3) {
            parts.add("Tối đa " + maxDiyDesigns + " bản DIY tự vẽ trên ứng dụng điện thoại");
        }
        if (maxCommissionRevisions > 0) {
            parts.add("Cộng thêm +" + maxCommissionRevisions + " lượt chỉnh sửa miễn phí cho mỗi đơn thiết kế riêng");
        }
        return parts.isEmpty() ? null : String.join(" · ", parts);
    }
}
