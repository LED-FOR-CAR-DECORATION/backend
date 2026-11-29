package com.lumintra.backend.commission;

import com.lumintra.backend.commerce.domain.model.CommissionArtworkSnapshot;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.commission.infrastructure.adapter.CustomerCommissionArtworkLookupAdapter;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionSubmissionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionSubmissionRepository;
import com.lumintra.backend.media.domain.service.MediaViewUrlResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerCommissionArtworkLookupAdapterTest {

    @Mock private CommissionRequestRepository commissionRequestRepository;
    @Mock private CommissionSubmissionRepository commissionSubmissionRepository;
    @Mock private MediaViewUrlResolver mediaViewUrlResolver;

    @InjectMocks private CustomerCommissionArtworkLookupAdapter adapter;

    private static CommissionRequestEntity completed(long id, long approvedSubmissionId, Instant updatedAt) {
        return CommissionRequestEntity.builder()
                .commissionId(id)
                .customerId(42L)
                .title("Commission " + id)
                .targetMatrixDimensions("64x32")
                .totalPrice(new BigDecimal("300000.00"))
                .status(CommissionStatus.COMPLETED)
                .approvedSubmissionId(approvedSubmissionId)
                .updatedAt(updatedAt)
                .build();
    }

    private static CommissionSubmissionEntity accepted(long submissionId, long commissionId) {
        return CommissionSubmissionEntity.builder()
                .submissionId(submissionId)
                .commissionId(commissionId)
                .imageUrl("media/" + submissionId + ".png")
                .status(CommissionSubmissionStatus.CUSTOMER_ACCEPTED)
                .deliveredAt(Instant.parse("2026-11-01T00:00:00Z"))
                .createdAt(Instant.parse("2026-10-30T00:00:00Z"))
                .build();
    }

    @Test
    @DisplayName("PERF-07 UTCID03 [N]: accepted submissions are loaded in one batch and their URLs signed")
    void findAcceptedArtwork_batchesSubmissionsAndSignsUrls() {
        Instant updatedAt = Instant.parse("2026-11-20T10:00:00Z");
        when(commissionRequestRepository
                .findAllByCustomerIdAndStatusAndApprovedSubmissionIdIsNotNullOrderByUpdatedAtDescCommissionIdDesc(
                        42L, CommissionStatus.COMPLETED))
                .thenReturn(List.of(completed(1L, 11L, updatedAt), completed(2L, 22L, null), completed(3L, 33L, null)));
        // 22 belongs to another commission and 33 is not CUSTOMER_ACCEPTED (not returned): both are skipped.
        when(commissionSubmissionRepository.findAllBySubmissionIdInAndStatus(
                anyCollection(), org.mockito.ArgumentMatchers.eq(CommissionSubmissionStatus.CUSTOMER_ACCEPTED)))
                .thenReturn(List.of(accepted(11L, 1L), accepted(22L, 99L)));
        when(mediaViewUrlResolver.toViewUrl(anyString())).thenAnswer(call -> "https://signed/" + call.getArgument(0));

        List<CommissionArtworkSnapshot> artwork = adapter.findAcceptedArtwork(42L);

        assertThat(artwork).hasSize(1);
        CommissionArtworkSnapshot item = artwork.getFirst();
        assertThat(item.commissionId()).isEqualTo(1L);
        assertThat(item.submissionId()).isEqualTo(11L);
        assertThat(item.imageUrl()).isEqualTo("https://signed/media/11.png");
        assertThat(item.completedAt()).isEqualTo(updatedAt);
    }

    @Test
    @DisplayName("PERF-07 UTCID04 [B]: no completed commission means no submission query")
    void findAcceptedArtwork_noCommissions_returnsEmpty() {
        when(commissionRequestRepository
                .findAllByCustomerIdAndStatusAndApprovedSubmissionIdIsNotNullOrderByUpdatedAtDescCommissionIdDesc(
                        42L, CommissionStatus.COMPLETED))
                .thenReturn(List.of());

        assertThat(adapter.findAcceptedArtwork(42L)).isEmpty();
        verifyNoInteractions(commissionSubmissionRepository, mediaViewUrlResolver);
    }
}
