package com.lumintra.backend.store;

import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.store.ProductNotPurchasedException;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import com.lumintra.backend.store.api.controller.ProductReviewController;
import com.lumintra.backend.store.api.request.SaveProductReviewRequest;
import com.lumintra.backend.store.api.response.MyProductReviewResponse;
import com.lumintra.backend.store.api.response.ProductReviewResponse;
import com.lumintra.backend.store.api.response.ProductReviewsResponse;
import com.lumintra.backend.store.application.ListProductReviewsUseCase;
import com.lumintra.backend.store.application.ManageMyProductReviewUseCase;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductReviewController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class ProductReviewControllerTest {
    private static final String PATH = "/api/store/products/5/reviews";
    private static final ProductReviewResponse REVIEW =
            new ProductReviewResponse(1L, "N. V. An", 5, "Sáng đẹp", Instant.EPOCH, Instant.EPOCH);

    @Autowired MockMvc mvc;
    @MockitoBean ListProductReviewsUseCase listUseCase;
    @MockitoBean ManageMyProductReviewUseCase myReviewUseCase;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    @Test
    void guestsReadReviews() throws Exception {
        when(listUseCase.execute(5L, 0, 5)).thenReturn(new ListProductReviewsUseCase.Result(
                new ProductReviewsResponse(5.0, 1, Map.of(5, 1L), List.of(REVIEW)),
                new PageImpl<>(List.of(REVIEW), PageRequest.of(0, 5), 1)));
        mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.averageRating").value(5.0))
                .andExpect(jsonPath("$.data.ratingCounts['5']").value(1))
                .andExpect(jsonPath("$.data.reviews[0].reviewerName").value("N. V. An"))
                .andExpect(jsonPath("$.meta.totalElements").value(1));
    }

    @Test
    void guestsAndEmployeesCannotUseMyReview() throws Exception {
        String body = "{\"rating\":5}";
        mvc.perform(get(PATH + "/me")).andExpect(status().isUnauthorized());
        mvc.perform(put(PATH + "/me").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(PATH + "/me").with(user("1").roles("STAFF"))).andExpect(status().isForbidden());
        mvc.perform(put(PATH + "/me").with(user("1").roles("STAFF"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(delete(PATH + "/me").with(user("1").roles("MANAGER"))).andExpect(status().isForbidden());
        verifyNoInteractions(myReviewUseCase);
    }

    @Test
    void customerReadsSavesAndDeletesOwnReview() throws Exception {
        when(myReviewUseCase.get(11L, 5L)).thenReturn(new MyProductReviewResponse(true, null));
        when(myReviewUseCase.save(11L, 5L, new SaveProductReviewRequest(5, "Sáng đẹp"))).thenReturn(REVIEW);

        mvc.perform(get(PATH + "/me").with(user("11").roles("CUSTOMER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canReview").value(true));
        mvc.perform(put(PATH + "/me").with(user("11").roles("CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5,\"comment\":\"Sáng đẹp\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating").value(5));
        mvc.perform(delete(PATH + "/me").with(user("11").roles("CUSTOMER"))).andExpect(status().isNoContent());
        verify(myReviewUseCase).delete(11L, 5L);
    }

    @Test
    void notPurchasedIsForbiddenWithItsOwnCode() throws Exception {
        when(myReviewUseCase.save(eq(11L), eq(5L), any())).thenThrow(new ProductNotPurchasedException());
        mvc.perform(put(PATH + "/me").with(user("11").roles("CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5}")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_PURCHASED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"rating\":0}", "{\"rating\":6}"})
    void invalidRatingIsRejected(String body) throws Exception {
        mvc.perform(put(PATH + "/me").with(user("11").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(myReviewUseCase);
    }

    @Test
    void tooLongCommentAndBadPagingAreRejected() throws Exception {
        mvc.perform(put(PATH + "/me").with(user("11").roles("CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5,\"comment\":\"" + "a".repeat(1001) + "\"}")).andExpect(status().isBadRequest());
        mvc.perform(get(PATH).param("size", "51")).andExpect(status().isBadRequest());
        mvc.perform(get(PATH).param("page", "-1")).andExpect(status().isBadRequest());
    }
}
