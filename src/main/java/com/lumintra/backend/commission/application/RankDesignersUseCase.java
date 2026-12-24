package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.infrastructure.persistence.repository.DesignerPunctualityRow;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionDrawingDeadlineRepository;
import com.lumintra.backend.commission.domain.model.DesignerPunctuality;
import com.lumintra.backend.commission.api.response.DesignerOptionResponse;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.DesignerWorkloadRow;
import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.model.SkillPointRules;
import com.lumintra.backend.iam.domain.service.DesignCriterionLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Orders active designers for an assignment: most skill points in the requested criteria first, then the fewest unfinished
 * commissions, then the highest on-time rate; full ties are listed by name. Designers without a match stay at the
 * end so staff can still choose them.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RankDesignersUseCase {

    /** The designer may still have to work on these. */
    static final Set<CommissionStatus> UNFINISHED = EnumSet.of(
            CommissionStatus.IN_PROGRESS,
            CommissionStatus.INTERNAL_REVIEW,
            CommissionStatus.INTERNAL_REVISION_REQUIRED,
            CommissionStatus.PREVIEW_DELIVERED,
            CommissionStatus.AWAITING_EXTRA_PAYMENT,
            CommissionStatus.AWAITING_ESTIMATE);

    private final EmployeeLookupService employeeLookupService;
    private final DesignCriterionLookupService criterionLookupService;
    private final CommissionRequestRepository commissionRequestRepository;
    private final CommissionDrawingDeadlineRepository drawingDeadlineRepository;

    public Page<DesignerOptionResponse> execute(String search, Collection<Long> criterionIds, Pageable pageable) {
        List<EmployeeProfileSnapshot> designers =
                employeeLookupService.findActiveDesigners(search, Pageable.unpaged()).getContent();
        if (designers.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, 0);
        }
        List<Long> designerIds = designers.stream().map(EmployeeProfileSnapshot::employeeId).toList();
        Set<Long> requested = criterionIds == null ? Set.of() : new HashSet<>(criterionIds);
        Map<Long, List<DesignerCriterionSnapshot>> criteria = criterionLookupService.findByDesignerIds(designerIds);
        Map<Long, Long> workload = countByDesigner(designerIds, UNFINISHED);
        Map<Long, Long> completed = countByDesigner(designerIds, Set.of(CommissionStatus.COMPLETED));

        Map<Long, DesignerPunctuality> punctuality = drawingDeadlineRepository.summarizeByDesigner(designerIds).stream()
                .collect(Collectors.toMap(DesignerPunctualityRow::designerId, row -> new DesignerPunctuality(
                        row.ratedCommissions(), row.lateCommissions(), row.lateFlags())));

        // The lookup already sorts by name and this sort is stable.
        List<DesignerOptionResponse> ranked = designers.stream()
                .map(designer -> toOption(designer, criteria, workload, completed, punctuality, requested))
                .sorted(Comparator.comparingInt(DesignerOptionResponse::matchedPoints).reversed()
                        .thenComparingLong(DesignerOptionResponse::activeCommissions)
                        .thenComparing(Comparator.comparingDouble((DesignerOptionResponse option) -> punctuality
                                .getOrDefault(option.designerId(), DesignerPunctuality.NO_DATA).rankingRate()).reversed()))
                .toList();
        if (pageable.isUnpaged()) {
            return new PageImpl<>(ranked);
        }
        int from = (int) Math.min(pageable.getOffset(), ranked.size());
        int to = Math.min(from + pageable.getPageSize(), ranked.size());
        return new PageImpl<>(ranked.subList(from, to), pageable, ranked.size());
    }

    private Map<Long, Long> countByDesigner(List<Long> designerIds, Set<CommissionStatus> statuses) {
        return commissionRequestRepository.countByDesigner(designerIds, statuses).stream()
                .collect(Collectors.toMap(DesignerWorkloadRow::designerId, DesignerWorkloadRow::commissions));
    }

    private static DesignerOptionResponse toOption(
            EmployeeProfileSnapshot designer,
            Map<Long, List<DesignerCriterionSnapshot>> criteria,
            Map<Long, Long> workload,
            Map<Long, Long> completed,
            Map<Long, DesignerPunctuality> punctuality,
            Set<Long> requested) {
        List<DesignerCriterionSnapshot> own = criteria.getOrDefault(designer.employeeId(), List.of());
        List<DesignerCriterionSnapshot> matched =
                own.stream().filter(item -> requested.contains(item.criterionId())).toList();
        DesignerPunctuality record = punctuality.getOrDefault(designer.employeeId(), DesignerPunctuality.NO_DATA);
        return new DesignerOptionResponse(
                designer.employeeId(), designer.fullName(), own, matched.size(),
                matched.stream().mapToInt(DesignerCriterionSnapshot::points).sum(),
                SkillPointRules.totalPoints(completed.getOrDefault(designer.employeeId(), 0L)),
                workload.getOrDefault(designer.employeeId(), 0L),
                record.ratedCommissions(), record.onTimeCommissions(), record.onTimePercent(), record.lateFlags());
    }
}
