package com.lumintra.backend.store.application;

import com.lumintra.backend.store.domain.model.MemberTier;

import com.lumintra.backend.shared.exception.store.PlanCodeAlreadyExistsException;
import com.lumintra.backend.shared.exception.store.StoreProductTagNotFoundException;
import com.lumintra.backend.store.api.request.CreateSubscriptionRequest;
import com.lumintra.backend.store.api.response.CreatedSubscriptionResponse;
import com.lumintra.backend.store.domain.event.StoreProductUpdatedEvent;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.TagRepository;

import lombok.RequiredArgsConstructor;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CreateSubscriptionUseCase {
    private final ProductRepository products;
    private final SubscriptionDetailRepository subscriptions;
    private final TagRepository tags;
    private final ApplicationEventPublisher events;

    @Transactional
    public CreatedSubscriptionResponse execute(CreateSubscriptionRequest request) {
        if (subscriptions.findByPlanCode(request.planCode()).isPresent()) {
            throw new PlanCodeAlreadyExistsException();
        }

        var ids =
                request.tagIds() == null
                        ? List.<Long>of()
                        : request.tagIds().stream().distinct().toList();
        var selectedTags = tags.findAllById(ids);
        if (selectedTags.size() != ids.size()) {
            throw new StoreProductTagNotFoundException();
        }

        var product =
                products.save(
                        ProductEntity.create(
                                request.planName(),
                                ProductType.SUBSCRIPTION,
                                request.basePrice(),
                                request.description(),
                                request.thumbnailUrl(),
                                request.galleryUrls() == null ? List.of() : request.galleryUrls(),
                                ProductStatus.PUBLISHED,
                                new HashSet<>(selectedTags)));
        int bonusRevisions =
                request.maxCommissionRevisions() == null ? 0 : request.maxCommissionRevisions();
        int maxMobileProfiles =
                request.maxMobileProfiles() == null ? 3 : request.maxMobileProfiles();
        int maxDiyDesigns =
                request.maxDiyDesigns() == null ? 3 : request.maxDiyDesigns();
        String perksDescription =
                buildPerksDescription(
                        maxMobileProfiles,
                        maxDiyDesigns,
                        bonusRevisions);
        var detail =
                SubscriptionDetailEntity.create(
                        product.getProductId(),
                        request.planCode(),
                        request.planName(),
                        request.lifetime(),
                        request.durationDays(),
                        false,
                        bonusRevisions,
                        maxMobileProfiles,
                        maxDiyDesigns,
                        Map.of(),
                        perksDescription);
        detail.applyDurationSeconds(request.lifetime() ? null : request.durationSeconds());
        detail.setMemberTier(request.memberTier());
        try {
            subscriptions.saveAndFlush(detail);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violation
                    && ("subscription_detail_plan_code_key".equals(violation.getConstraintName())
                            || "uq_subscription_detail_plan_code"
                                    .equals(violation.getConstraintName()))) {
                throw new PlanCodeAlreadyExistsException();
            }
            throw ex;
        }
        events.publishEvent(new StoreProductUpdatedEvent(product.getProductId()));

        return new CreatedSubscriptionResponse(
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
                ids,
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
