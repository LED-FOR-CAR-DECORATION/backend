package com.lumintra.backend.commission.infrastructure.adapter;

import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.service.DesignerCompletedWorkLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class DesignerCompletedWorkLookupAdapter implements DesignerCompletedWorkLookupService {

    private final CommissionRequestRepository commissions;

    @Override
    @Transactional(readOnly = true)
    public long countCompletedCommissions(Long designerId) {
        return commissions.countByAssignedDesignerIdAndStatus(designerId, CommissionStatus.COMPLETED);
    }
}
