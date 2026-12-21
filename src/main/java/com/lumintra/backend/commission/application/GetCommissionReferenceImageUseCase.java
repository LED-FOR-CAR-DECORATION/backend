package com.lumintra.backend.commission.application;

import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionAttachmentEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionAttachmentRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.media.domain.service.MediaContentReader;
import com.lumintra.backend.media.domain.service.MediaContentReader.ImageContent;
import com.lumintra.backend.shared.exception.commission.CommissionNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * Streams a customer's reference image through the API so the assigned designer can import it straight onto the
 * studio canvas. Only the designer currently assigned to the commission may read it.
 * <p>
 * Not transactional on purpose: the storage download must not hold a database connection.
 */
@Service
@RequiredArgsConstructor
public class GetCommissionReferenceImageUseCase {

    private static final Logger log = LoggerFactory.getLogger(GetCommissionReferenceImageUseCase.class);

    private final CommissionRequestRepository commissionRequestRepository;
    private final CommissionAttachmentRepository commissionAttachmentRepository;
    private final MediaContentReader mediaContentReader;

    public ImageContent execute(Long commissionId, Long attachmentId, Long designerId) {
        CommissionRequestEntity commission = commissionRequestRepository.findById(commissionId)
                .orElseThrow(() -> new CommissionNotFoundException(
                        "Commission request not found with id: " + commissionId));

        if (designerId == null || !designerId.equals(commission.getAssignedDesignerId())) {
            log.warn("Reference image denied: caller is not the assigned designer [commissionId={}] [designerId={}]",
                    commissionId, designerId);
            throw new AccessDeniedException("You are not the designer assigned to this commission ticket.");
        }

        CommissionAttachmentEntity attachment = commissionAttachmentRepository
                .findByAttachmentIdAndCommissionId(attachmentId, commissionId)
                .orElseThrow(() -> new CommissionNotFoundException(
                        "Reference image " + attachmentId + " not found on commission " + commissionId + "."));

        ImageContent image = mediaContentReader.readImage(attachment.getImageUrl());
        log.info("Reference image served [commissionId={}] [attachmentId={}] [designerId={}] [bytes={}]",
                commissionId, attachmentId, designerId, image.bytes().length);
        return image;
    }
}
