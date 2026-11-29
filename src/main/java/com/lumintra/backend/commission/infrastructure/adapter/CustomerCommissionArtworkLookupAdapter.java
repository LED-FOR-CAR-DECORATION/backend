package com.lumintra.backend.commission.infrastructure.adapter;

import com.lumintra.backend.commerce.domain.model.CommissionArtworkSnapshot;
import com.lumintra.backend.commerce.domain.service.CustomerCommissionArtworkLookupService;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionSubmissionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionSubmissionRepository;
import com.lumintra.backend.media.domain.service.MediaViewUrlResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * PERF-07: two queries for the whole gallery (completed commissions + their accepted submissions). The client used to
 * page through {@code /api/commissions/my?status=COMPLETED} and then load each commission detail.
 */
@Component
@RequiredArgsConstructor
public class CustomerCommissionArtworkLookupAdapter implements CustomerCommissionArtworkLookupService {

    private final CommissionRequestRepository commissionRequestRepository;
    private final CommissionSubmissionRepository commissionSubmissionRepository;
    private final MediaViewUrlResolver mediaViewUrlResolver;

    @Override
    @Transactional(readOnly = true)
    public List<CommissionArtworkSnapshot> findAcceptedArtwork(Long customerId) {
        if (customerId == null || customerId <= 0) {
            return List.of();
        }
        List<CommissionRequestEntity> commissions = commissionRequestRepository
                .findAllByCustomerIdAndStatusAndApprovedSubmissionIdIsNotNullOrderByUpdatedAtDescCommissionIdDesc(
                        customerId, CommissionStatus.COMPLETED);
        if (commissions.isEmpty()) {
            return List.of();
        }
        Map<Long, CommissionSubmissionEntity> acceptedById = commissionSubmissionRepository
                .findAllBySubmissionIdInAndStatus(
                        commissions.stream().map(CommissionRequestEntity::getApprovedSubmissionId).toList(),
                        CommissionSubmissionStatus.CUSTOMER_ACCEPTED)
                .stream()
                .collect(Collectors.toMap(CommissionSubmissionEntity::getSubmissionId, Function.identity(), (a, b) -> a));

        List<CommissionArtworkSnapshot> artwork = new ArrayList<>();
        for (CommissionRequestEntity commission : commissions) {
            CommissionSubmissionEntity accepted = acceptedById.get(commission.getApprovedSubmissionId());
            // Same guard as the client had: the approved submission must belong to this commission.
            if (accepted == null || !commission.getCommissionId().equals(accepted.getCommissionId())) {
                continue;
            }
            artwork.add(new CommissionArtworkSnapshot(
                    commission.getCommissionId(),
                    accepted.getSubmissionId(),
                    commission.getTitle(),
                    commission.getTargetMatrixDimensions(),
                    mediaViewUrlResolver.toViewUrl(accepted.getImageUrl()),
                    commission.getTotalPrice(),
                    firstNonNull(commission.getUpdatedAt(), accepted.getDeliveredAt(), accepted.getCreatedAt())));
        }
        return artwork;
    }

    private static Instant firstNonNull(Instant... values) {
        for (Instant value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
