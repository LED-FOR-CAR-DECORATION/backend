package com.lumintra.backend.iam.api.controller;

import com.lumintra.backend.iam.api.request.AddDesignerSkillRequest;
import com.lumintra.backend.iam.api.response.DesignerSkillResponse;
import com.lumintra.backend.iam.application.ManageDesignerSkillsUseCase;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.iam.DesignerSkillConflictException;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DesignerSkillController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class DesignerSkillControllerTest {

    private static final String PATH = "/api/management/designer/skills";

    @Autowired MockMvc mvc;
    @MockitoBean ManageDesignerSkillsUseCase useCase;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    @Test
    @DisplayName("N: DESIGNER lists, adds and removes skills")
    void designerManagesSkills() throws Exception {
        var anime = new DesignerSkillResponse(7L, "Anime", Instant.parse("2026-12-21T08:00:00Z"));
        when(useCase.list("5")).thenReturn(List.of(anime));
        when(useCase.add("5", new AddDesignerSkillRequest("Anime"))).thenReturn(anime);

        mvc.perform(get(PATH).with(user("5").roles("DESIGNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].name").value("Anime"));
        mvc.perform(post(PATH).with(user("5").roles("DESIGNER"))
                        .contentType("application/json").content("{\"name\":\"Anime\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.skillId").value(7));
        mvc.perform(delete(PATH + "/7").with(user("5").roles("DESIGNER"))).andExpect(status().isNoContent());
        verify(useCase).remove("5", 7L);
    }

    @Test
    @DisplayName("A: Other roles get 403, guests 401, bad names 400 and duplicates 409")
    void rejects() throws Exception {
        for (String role : List.of("CUSTOMER", "STAFF", "MANAGER", "ADMIN")) {
            mvc.perform(get(PATH).with(user("5").roles(role))).andExpect(status().isForbidden());
        }
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        for (String name : List.of("   ", "x".repeat(51))) {
            mvc.perform(post(PATH).with(user("5").roles("DESIGNER"))
                            .contentType("application/json").content("{\"name\":\"" + name + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(useCase);

        when(useCase.add(eq("5"), any())).thenThrow(DesignerSkillConflictException.duplicate("Anime"));
        mvc.perform(post(PATH).with(user("5").roles("DESIGNER"))
                        .contentType("application/json").content("{\"name\":\"Anime\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DESIGNER_SKILL_ALREADY_EXISTS"));
    }
}
