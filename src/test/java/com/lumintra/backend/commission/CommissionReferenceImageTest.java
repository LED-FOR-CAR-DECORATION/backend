package com.lumintra.backend.commission;

import com.lumintra.backend.commission.api.controller.CommissionReferenceImageController;
import com.lumintra.backend.commission.application.GetCommissionReferenceImageUseCase;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionAttachmentEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionAttachmentRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.media.domain.service.MediaContentReader;
import com.lumintra.backend.media.domain.service.MediaContentReader.ImageContent;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Controller and use case together: who may read a customer's reference image. */
@WebMvcTest(CommissionReferenceImageController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class,
        GetCommissionReferenceImageUseCase.class})
class CommissionReferenceImageTest {

    private static final String PATH = "/api/management/commissions/105/attachments/201/content";
    private static final String KEY = "commissions/references/42/photo.png";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};

    @Autowired MockMvc mvc;
    @MockitoBean CommissionRequestRepository commissions;
    @MockitoBean CommissionAttachmentRepository attachments;
    @MockitoBean MediaContentReader reader;
    @MockitoBean InternalEmployeeAccessService employees;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    @BeforeEach
    void setUp() {
        CommissionRequestEntity commission = Mockito.mock(CommissionRequestEntity.class);
        when(commission.getAssignedDesignerId()).thenReturn(5L);
        when(commissions.findById(105L)).thenReturn(Optional.of(commission));
        when(attachments.findByAttachmentIdAndCommissionId(201L, 105L))
                .thenReturn(Optional.of(CommissionAttachmentEntity.create(105L, KEY, null, 0)));
        when(reader.readImage(KEY)).thenReturn(new ImageContent("image/png", PNG));
        when(employees.requireActiveEmployeeId(any(), eq(Set.of("DESIGNER"))))
                .thenAnswer(call -> Long.valueOf(call.<String>getArgument(0)));
    }

    @Test
    @DisplayName("N: The assigned designer receives the image bytes")
    void assignedDesigner_getsImage() throws Exception {
        mvc.perform(get(PATH).with(user("5").roles("DESIGNER")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG));
    }

    @Test
    @DisplayName("A: Another designer, other roles and guests never reach storage")
    void othersAreRefused() throws Exception {
        mvc.perform(get(PATH).with(user("6").roles("DESIGNER"))).andExpect(status().isForbidden());
        for (String role : List.of("CUSTOMER", "STAFF", "MANAGER")) {
            mvc.perform(get(PATH).with(user("5").roles(role))).andExpect(status().isForbidden());
        }
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        verifyNoInteractions(reader);
    }

    @Test
    @DisplayName("A: An attachment of another commission is not found")
    void foreignAttachment_notFound() throws Exception {
        mvc.perform(get("/api/management/commissions/105/attachments/999/content").with(user("5").roles("DESIGNER")))
                .andExpect(status().isNotFound());
        verifyNoInteractions(reader);
    }
}
