package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.response.DesignerDeadlineRecordResponse;
import com.lumintra.backend.commission.domain.model.DesignerPunctuality;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionDrawingDeadlineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** A designer's own on-time rate and late flags. */
@Service
@RequiredArgsConstructor
public class GetDesignerDeadlineRecordUseCase {

    private final CommissionDrawingDeadlineRepository deadlines;

    @Transactional(readOnly = true)
    public DesignerDeadlineRecordResponse execute(Long designerId) {
        DesignerPunctuality punctuality = deadlines.summarizeByDesigner(List.of(designerId)).stream()
                .findFirst()
                .map(row -> new DesignerPunctuality(row.ratedCommissions(), row.lateCommissions(), row.lateFlags()))
                .orElse(DesignerPunctuality.NO_DATA);
        return new DesignerDeadlineRecordResponse(
                punctuality.ratedCommissions(), punctuality.onTimeCommissions(),
                punctuality.onTimePercent(), punctuality.lateFlags());
    }
}
