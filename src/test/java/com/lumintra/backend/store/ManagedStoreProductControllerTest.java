package com.lumintra.backend.store;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lumintra.backend.iam.domain.service.TokenBlacklistService;
import com.lumintra.backend.iam.infrastructure.security.JwtTokenProvider;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.shared.exception.store.StoreProductReferenceException;
import com.lumintra.backend.shared.exception.store.StoreProductReferenceException.Reason;
import com.lumintra.backend.shared.response.PaginationMeta;
import com.lumintra.backend.shared.security.JwtAuthenticationFilter;
import com.lumintra.backend.shared.security.SecurityConfig;
import com.lumintra.backend.store.api.controller.ManagedStoreProductController;
import com.lumintra.backend.store.api.response.CreatedStoreProductResponse;
import com.lumintra.backend.store.api.response.ManagedStoreProductResponse;
import com.lumintra.backend.store.application.CountManagedStoreProductsByStatusUseCase;
import com.lumintra.backend.store.application.CreateStoreProductUseCase;
import com.lumintra.backend.store.application.GetManagedStoreProductDetailUseCase;
import com.lumintra.backend.store.application.ListManagedStoreProductsUseCase;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;

import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

@WebMvcTest(ManagedStoreProductController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
class ManagedStoreProductControllerTest {
    private static final String PATH = "/api/management/admin/store/products";
    private static final String BODY =
            "{\"productName\":\"LED\",\"productType\":\"LED\",\"basePrice\":0}";

    @Autowired MockMvc mvc;
    @MockitoBean CreateStoreProductUseCase useCase;
    @MockitoBean ListManagedStoreProductsUseCase listUseCase;
    @MockitoBean GetManagedStoreProductDetailUseCase detailUseCase;
    @MockitoBean CountManagedStoreProductsByStatusUseCase statusCountsUseCase;
    @MockitoBean JwtTokenProvider jwt;
    @MockitoBean TokenBlacklistService blacklist;
    @MockitoBean Tracer tracer;

    @Test
    void managerAndAdminCanListManagedProductsWithStatusAndTypeFilters() throws Exception {
        var item = ManagedStoreProductResponse.Item.builder()
                .productId(3L)
                .productName("LED Prototype")
                .productType(ProductType.LED)
                .status(ProductStatus.UNPUBLISHED)
                .basePrice(new BigDecimal("299000.00"))
                .galleryUrls(List.of())
                .tags(List.of())
                .build();
        when(listUseCase.execute(ProductType.LED, ProductStatus.UNPUBLISHED, 0, 50))
                .thenReturn(new ManagedStoreProductResponse(
                        List.of(item),
                        new PaginationMeta(0, 50, 1L, 1, false, false)));

        mvc.perform(get(PATH)
                        .param("productType", "LED")
                        .param("status", "UNPUBLISHED")
                        .param("page", "0")
                        .param("size", "50")
                        .with(user("1").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productId").value(3))
                .andExpect(jsonPath("$.data[0].status").value("UNPUBLISHED"))
                .andExpect(jsonPath("$.meta.totalElements").value(1));

        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).with(user("1").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(PATH).param("status", "INVALID").with(user("1").roles("MANAGER")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void perf15_detailAndStatusCountsForManagers() throws Exception {
        var item = ManagedStoreProductResponse.Item.builder()
                .productId(7L)
                .productName("Draft")
                .productType(ProductType.CHARACTER)
                .status(ProductStatus.UNPUBLISHED)
                .galleryUrls(List.of())
                .tags(List.of())
                .build();
        when(detailUseCase.execute(7L)).thenReturn(item);
        when(statusCountsUseCase.execute(ProductType.CHARACTER)).thenReturn(
                new com.lumintra.backend.store.api.response.ProductStatusCountsResponse(5L, List.of(
                        new com.lumintra.backend.store.api.response.ProductStatusCountsResponse.StatusCount(ProductStatus.UNPUBLISHED, 1L),
                        new com.lumintra.backend.store.api.response.ProductStatusCountsResponse.StatusCount(ProductStatus.PUBLISHED, 4L))));

        mvc.perform(get(PATH + "/7").with(user("1").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(7))
                .andExpect(jsonPath("$.data.status").value("UNPUBLISHED"));
        mvc.perform(get(PATH + "/status-counts").param("productType", "CHARACTER").with(user("1").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.counts[1].status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.counts[1].count").value(4));

        mvc.perform(get(PATH + "/7").with(user("1").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/status-counts").with(user("1").roles("DESIGNER"))).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/0").with(user("1").roles("MANAGER"))).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsReviewVideoThatIsNotYoutubeOrNotForAnLed() throws Exception {
        String led = "{\"productName\":\"LED\",\"productType\":\"LED\",\"basePrice\":0,\"ledModelId\":1,"
                + "\"reviewVideoUrl\":\"%s\"}";
        String character = "{\"productName\":\"Cat\",\"productType\":\"CHARACTER\",\"basePrice\":0,\"characterVersionId\":1,"
                + "\"reviewVideoUrl\":\"https://youtu.be/3AVt0jK6KXk\"}";
        for (String body : List.of(
                led.formatted("https://vimeo.com/123456789"), led.formatted("javascript:alert(1)"), character)) {
            mvc.perform(post(PATH).with(user("1").roles("MANAGER")).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(useCase);
    }

    @Test
    void managerAndAdminReceiveCreatedProduct() throws Exception {
        when(useCase.execute(any()))
                .thenReturn(
                        new CreatedStoreProductResponse(
                                42L,
                                "LED",
                                ProductType.LED,
                                BigDecimal.ZERO,
                                null,
                                null,
                                List.of(),
                                ProductStatus.UNPUBLISHED,
                                List.of(),
                                null,
                                null,
                                null));
        for (String role : List.of("MANAGER", "ADMIN", "DESIGNER")) {
            mvc.perform(
                            post(PATH)
                                    .with(user("1").roles(role))
                                    .contentType("application/json")
                                    .content(BODY))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.productId").value(42))
                    .andExpect(jsonPath("$.data.status").value("UNPUBLISHED"));
        }
    }

    @Test
    void rejectsUnauthorizedCallers() throws Exception {
        mvc.perform(post(PATH).contentType("application/json").content(BODY))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        post(PATH)
                                .with(user("1").roles("CUSTOMER"))
                                .contentType("application/json")
                                .content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(useCase);
    }

    @Test
    void validatesTypeLinksPriceTagsAndNestedLedDetails() throws Exception {
        for (String body :
                List.of(
                        BODY.replace("\"LED\",\"basePrice\"", "\"CHARACTER\",\"basePrice\""),
                        BODY.replace(":0}", ":-1}"),
                        BODY.replace(":0}", ":0,\"tagIds\":[0]}"),
                        BODY.replace(
                                ":0}",
                                ":0,\"ledDetails\":{\"modelName\":\"LED\",\"stockQuantity\":-1}}"))) {
            mvc.perform(
                            post(PATH)
                                    .with(user("1").roles("ADMIN"))
                                    .contentType("application/json")
                                    .content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(useCase);
    }

    @Test
    void rejectsCreatingAnLedModelWithoutFirmwareThroughTheStore() throws Exception {
        String body = BODY.replace(":0}", ":0,\"ledDetails\":{\"modelName\":\"LED\",\"stockQuantity\":1}}");
        mvc.perform(post(PATH).with(user("1").roles("ADMIN")).contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(useCase);
    }

    @Test
    void translatesReferenceFailures() throws Exception {
        for (Reason reason : Reason.values()) {
            doThrow(new StoreProductReferenceException(reason, "Invalid reference"))
                    .when(useCase)
                    .execute(any());
            int expected = (reason == Reason.CHARACTER_VERSION_ALREADY_LINKED
                    || reason == Reason.LED_MODEL_ALREADY_LINKED)
                    ? 409
                    : (reason == Reason.CHARACTER_TYPE_NOT_ALLOWED_FOR_STORE ? 400 : 404);
            mvc.perform(
                            post(PATH)
                                    .with(user("1").roles("ADMIN"))
                                    .contentType("application/json")
                                    .content(BODY))
                    .andExpect(status().is(expected))
                    .andExpect(jsonPath("$.code").value(reason.name()));
        }
    }
}
