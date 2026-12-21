package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.api.response.CommissionDeadlineAlertResponse;
import com.lumintra.backend.commission.application.service.CommissionSlaWorker;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deadline alerts, most urgent first. They are read from the commissions themselves, so an alert ends as soon as the
 * work is handed in, reassigned or finished.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ListCommissionDeadlineAlertsUseCase {

    /** How long before the deadline a designer is reminded. */
    public static final Duration REMINDER_WINDOW = Duration.ofHours(24);
    static final Limit MAX_ALERTS = Limit.of(50);
    /** The designer still owes the drawing; during INTERNAL_REVIEW it is the reviewer who is late. */
    static final Set<CommissionStatus> DRAWING =
            EnumSet.of(CommissionStatus.IN_PROGRESS, CommissionStatus.INTERNAL_REVISION_REQUIRED);

    private final CommissionRequestRepository commissions;
    private final EmployeeLookupService employees;

    /** The designer's own drawings that are late or due within {@link #REMINDER_WINDOW}. */
    public List<CommissionDeadlineAlertResponse> forDesigner(Long designerId, Instant now) {
        return toAlerts(commissions.findByStatusInAndSlaDueAtLessThanEqualAndAssignedDesignerIdOrderBySlaDueAtAsc(
                DRAWING, now.plus(REMINDER_WINDOW), designerId, MAX_ALERTS), now);
    }

    /** Late commissions the staff member is responsible for. */
    public List<CommissionDeadlineAlertResponse> forStaff(Long staffId, Instant now) {
        return toAlerts(commissions.findByStatusInAndSlaDueAtLessThanEqualAndAssignedStaffIdOrderBySlaDueAtAsc(
                CommissionSlaWorker.SLA_TRACKED_STATUSES, now, staffId, MAX_ALERTS), now);
    }

    /** Every late commission. */
    public List<CommissionDeadlineAlertResponse> forManager(Instant now) {
        return toAlerts(commissions.findByStatusInAndSlaDueAtLessThanEqualOrderBySlaDueAtAsc(
                CommissionSlaWorker.SLA_TRACKED_STATUSES, now, MAX_ALERTS), now);
    }

    private List<CommissionDeadlineAlertResponse> toAlerts(List<CommissionRequestEntity> rows, Instant now) {
        Collection<Long> designerIds = rows.stream()
                .map(CommissionRequestEntity::getAssignedDesignerId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, EmployeeProfileSnapshot> designers =
                designerIds.isEmpty() ? Map.of() : employees.findProfilesByEmployeeIds(designerIds);
        return rows.stream().map(row -> {
            EmployeeProfileSnapshot designer =
                    row.getAssignedDesignerId() == null ? null : designers.get(row.getAssignedDesignerId());
            return new CommissionDeadlineAlertResponse(
                    row.getCommissionId(), row.getTitle(), row.getStatus(), row.getSlaDueAt(),
                    !row.getSlaDueAt().isAfter(now), designer == null ? null : designer.fullName());
        }).toList();
    }
}
