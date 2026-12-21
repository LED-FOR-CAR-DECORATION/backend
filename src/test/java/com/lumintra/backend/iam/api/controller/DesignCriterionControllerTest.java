package com.lumintra.backend.iam.api.controller;

import com.lumintra.backend.iam.api.response.DesignerSkillsResponse;
import com.lumintra.backend.iam.application.ManageDesignCriteriaUseCase;
import com.lumintra.backend.iam.application.ManageDesignerCriteriaUseCase;
import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.iam.domain.model.DesignerCriterionSnapshot;
import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.iam.DesignCriterionConflictException;
import com.lumintra.backend.shared.exception.iam.DesignCriterionNotFoundException;
import com.lumintra.backend.shared.exception.iam.SkillPointsExceededException;
import com.lumintra.backend.shared.exception.iam.SkillPointsLockedException;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DesignCriterionController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class DesignCriterionControllerTest {

    private static final String LIST = "/api/management/design-criteria";
    private static final String OWN = "/api/management/designer/criteria";
    private static final String FOR_DESIGNER = "/api/management/designers/5/criteria";
    private static final DesignCriterionSnapshot ANIME = new DesignCriterionSnapshot(1L, "Anime");
    private static final String THREE_POINTS = "{\"criteria\":[{\"criterionId\":1,\"points\":3}]}";
    private static final DesignerSkillsResponse SKILLS =
            new DesignerSkillsResponse(12, 9, 2, List.of(new DesignerCriterionSnapshot(1L, "Anime", 3)));

    @Autowired MockMvc mvc;
    @MockitoBean ManageDesignCriteriaUseCase catalogue;
    @MockitoBean ManageDesignerCriteriaUseCase designerCriteria;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String json) {
        return request.contentType("application/json").content(json);
    }

    @Test
    @DisplayName("N: managers edit the list, designers their own set, everyone internal reads the list")
    void allowed() throws Exception {
        when(catalogue.list()).thenReturn(List.of(ANIME));
        when(catalogue.create("Anime")).thenReturn(ANIME);
        when(catalogue.rename(1L, "Anime")).thenReturn(ANIME);
        when(designerCriteria.replaceOwn("5", Map.of(1L, 3))).thenReturn(SKILLS);
        when(designerCriteria.replaceFor(5L, Map.of(1L, 3))).thenReturn(SKILLS);

        for (String role : List.of("DESIGNER", "STAFF", "MANAGER", "ADMIN")) {
            mvc.perform(get(LIST).with(user("5").roles(role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].name").value("Anime"));
        }
        for (String role : List.of("MANAGER", "ADMIN")) {
            mvc.perform(body(post(LIST), "{\"name\":\"Anime\"}").with(user("1").roles(role)))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.criterionId").value(1));
            mvc.perform(body(put(LIST + "/1"), "{\"name\":\"Anime\"}").with(user("1").roles(role))).andExpect(status().isOk());
            mvc.perform(delete(LIST + "/1").with(user("1").roles(role))).andExpect(status().isNoContent());
            mvc.perform(body(put(FOR_DESIGNER), THREE_POINTS).with(user("1").roles(role)))
                    .andExpect(status().isOk());
        }
        mvc.perform(body(put(OWN), THREE_POINTS).with(user("5").roles("DESIGNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.criteria[0].points").value(3))
                .andExpect(jsonPath("$.data.totalPoints").value(12))
                .andExpect(jsonPath("$.data.remainingPoints").value(9));
    }

    @Test
    @DisplayName("A: designers and staff cannot edit the list or another designer; customers and guests see nothing")
    void forbidden() throws Exception {
        for (String role : List.of("CUSTOMER", "DESIGNER", "STAFF")) {
            mvc.perform(body(post(LIST), "{\"name\":\"X\"}").with(user("5").roles(role))).andExpect(status().isForbidden());
            mvc.perform(delete(LIST + "/1").with(user("5").roles(role))).andExpect(status().isForbidden());
            mvc.perform(body(put(FOR_DESIGNER), THREE_POINTS).with(user("5").roles(role)))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(LIST).with(user("9").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(body(put(OWN), THREE_POINTS).with(user("3").roles("STAFF"))).andExpect(status().isForbidden());
        mvc.perform(get(LIST)).andExpect(status().isUnauthorized());
        verifyNoInteractions(catalogue, designerCriteria);
    }

    @Test
    @DisplayName("A: bad input is 400, a duplicate 409 and an unknown criterion 404")
    void errors() throws Exception {
        for (String json : List.of("{\"name\":\"  \"}", "{\"name\":\"" + "x".repeat(51) + "\"}")) {
            mvc.perform(body(post(LIST), json).with(user("1").roles("MANAGER"))).andExpect(status().isBadRequest());
        }
        for (String json : List.of("{}", "{\"criteria\":[null]}", "{\"criteria\":[{\"criterionId\":1}]}",
                "{\"criteria\":[{\"criterionId\":0,\"points\":1}]}",
                "{\"criteria\":[{\"criterionId\":1,\"points\":0}]}")) {
            mvc.perform(body(put(OWN), json).with(user("5").roles("DESIGNER"))).andExpect(status().isBadRequest());
        }
        when(designerCriteria.replaceOwn("5", Map.of(1L, 3))).thenThrow(new SkillPointsExceededException(13, 12));
        mvc.perform(body(put(OWN), THREE_POINTS).with(user("5").roles("DESIGNER")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SKILL_POINTS_EXCEEDED"));
        when(designerCriteria.replaceOwn("5", Map.of(1L, 40))).thenThrow(new SkillPointsLockedException(2L, 5));
        mvc.perform(body(put(OWN), "{\"criteria\":[{\"criterionId\":1,\"points\":40}]}").with(user("5").roles("DESIGNER")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SKILL_POINTS_LOCKED"));
        when(catalogue.create("Anime")).thenThrow(new DesignCriterionConflictException("Anime"));
        mvc.perform(body(post(LIST), "{\"name\":\"Anime\"}").with(user("1").roles("MANAGER")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESIGN_CRITERION_ALREADY_EXISTS"));
        doThrow(new DesignCriterionNotFoundException(8L)).when(catalogue).remove(8L);
        mvc.perform(delete(LIST + "/8").with(user("1").roles("MANAGER")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN_CRITERION_NOT_FOUND"));
    }
}
