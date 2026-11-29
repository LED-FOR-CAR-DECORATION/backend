package com.lumintra.backend.store;

import com.lumintra.backend.device.domain.model.LedModelSnapshot;
import com.lumintra.backend.device.domain.service.LedModelLookupService;
import com.lumintra.backend.shared.exception.GlobalExceptionHandler;
import com.lumintra.backend.store.api.controller.StoreRecommendationController;
import com.lumintra.backend.store.api.response.RecommendedProductResponse;
import com.lumintra.backend.store.application.GetBestSellingProductsUseCase;
import com.lumintra.backend.store.application.GetCartRecommendationsUseCase;
import com.lumintra.backend.store.application.GetNewLedArrivalsUseCase;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.mapper.ProductMapper;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.BundleComposition;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.CustomerRecommendationProfile;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.NewLedArrivalRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.StoreRecommendationQueryRepository.ProductSalesRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class StoreRecommendationUseCasesTest {

    @Mock
    private StoreRecommendationQueryRepository recommendationQueryRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private SubscriptionDetailRepository subscriptionDetailRepository;

    @Mock
    private LedModelLookupService ledModelLookupService;

    @Mock
    private Tracer tracer;

    private ProductMapper productMapper;
    private GetBestSellingProductsUseCase bestSellingUseCase;
    private GetNewLedArrivalsUseCase newLedArrivalsUseCase;
    private GetCartRecommendationsUseCase cartRecommendationsUseCase;

    @BeforeEach
    void setUp() {
        productMapper = new ProductMapper();
        bestSellingUseCase = new GetBestSellingProductsUseCase(
                recommendationQueryRepository, productRepository, subscriptionDetailRepository, productMapper);
        newLedArrivalsUseCase = new GetNewLedArrivalsUseCase(
                recommendationQueryRepository, productRepository, ledModelLookupService, productMapper);
        cartRecommendationsUseCase = new GetCartRecommendationsUseCase(
                recommendationQueryRepository, productRepository, subscriptionDetailRepository, productMapper);
    }

    @Test
    @DisplayName("Best sellers preserves sales rank order, assigns Top #N reason, and defaults to 8")
    void bestSellers_preservesRankAndReasons() {
        ProductEntity led = product(1L, "Lumintra Matrix 64x64 Pro", ProductType.LED, "250000.00", Set.of());
        ProductEntity character = product(2L, "Capybara Ôm Táo Đỏ", ProductType.CHARACTER, "30000.00", Set.of());

        when(recommendationQueryRepository.findBestSellingPublishedProducts(8)).thenReturn(List.of(
                new ProductSalesRow(2L, 14L),
                new ProductSalesRow(1L, 0L)
        ));
        when(productRepository.findAllWithTagsByProductIdIn(List.of(2L, 1L))).thenReturn(List.of(led, character));

        List<RecommendedProductResponse> items = bestSellingUseCase.execute(null);

        assertThat(items).hasSize(2);
        assertThat(items.get(0).productId()).isEqualTo(2L);
        assertThat(items.get(0).rank()).isEqualTo(1);
        assertThat(items.get(0).soldCount()).isEqualTo(14L);
        assertThat(items.get(0).reason()).isEqualTo("Top #1 bán chạy");
        assertThat(items.get(1).productId()).isEqualTo(1L);
        assertThat(items.get(1).rank()).isEqualTo(2);
        assertThat(items.get(1).reason()).isEqualTo("Sản phẩm nổi bật");
    }

    @Test
    @DisplayName("New LED arrivals enriches LED specifications, stock quantity, and latestStockedAt")
    void newLedArrivals_enrichesLedDetails() {
        Instant stockedAt = Instant.parse("2026-11-28T10:00:00Z");
        ProductEntity led = product(10L, "Lumintra Matrix 64x64 Ultra", ProductType.LED, "390000.00", Set.of());
        LedModelSnapshot snapshot = new LedModelSnapshot(
                100L, "Lumintra Matrix 64x64 Ultra",
                Map.of("resolution", "64x64", "connectivity", "BLE + Wi-Fi"), 12L, 10L);

        when(recommendationQueryRepository.findNewLedArrivals(5)).thenReturn(List.of(
                new NewLedArrivalRow(10L, 100L, "Lumintra Matrix 64x64 Ultra", 12L, stockedAt)
        ));
        when(productRepository.findAllWithTagsByProductIdIn(List.of(10L))).thenReturn(List.of(led));
        when(ledModelLookupService.findByModelIds(List.of(100L))).thenReturn(Map.of(100L, snapshot));
        when(recommendationQueryRepository.findAllPublishedSalesCounts()).thenReturn(Map.of(10L, 3L));

        List<RecommendedProductResponse> items = newLedArrivalsUseCase.execute(null);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).productId()).isEqualTo(10L);
        assertThat(items.get(0).latestStockedAt()).isEqualTo(stockedAt);
        assertThat(items.get(0).reason()).isEqualTo("Mẫu LED mới nhập kho");
        assertThat(items.get(0).ledDetails()).isNotNull();
        assertThat(items.get(0).ledDetails().stockQuantity()).isEqualTo(12L);
        assertThat(items.get(0).ledDetails().specifications()).containsEntry("resolution", "64x64");
    }

    @Test
    @DisplayName("Cart recommendations exclude owned characters/bundles & in-cart items, and prioritize cross-sell + history tags")
    void cartRecommendations_excludesOwnedAndPersonalizes() {
        TagEntity animeTag = tag(1L, "Anime");
        TagEntity cuteTag = tag(2L, "Dễ thương");

        ProductEntity ledInCart = product(1L, "Lumintra Matrix 64x64 Pro", ProductType.LED, "250000.00", Set.of());
        ProductEntity ownedChar = product(2L, "Nezuko", ProductType.CHARACTER, "99000.00", Set.of(animeTag));
        ProductEntity matchingAnimeChar = product(3L, "Sakura Miku", ProductType.CHARACTER, "59000.00", Set.of(animeTag));
        ProductEntity otherChar = product(4L, "Heo Hồng", ProductType.CHARACTER, "25000.00", Set.of(cuteTag));
        ProductEntity bundleWithOwnedChar = product(5L, "Combo Bộ Ba Anime", ProductType.BUNDLE, "129000.00", Set.of(animeTag));
        ProductEntity outOfStockLed = product(6L, "LED Hết Hàng", ProductType.LED, "145000.00", Set.of());

        when(productRepository.findAllWithTagsByStatus(ProductStatus.PUBLISHED)).thenReturn(List.of(
                ledInCart, ownedChar, matchingAnimeChar, otherChar, bundleWithOwnedChar, outOfStockLed
        ));
        when(recommendationQueryRepository.loadCustomerRecommendationProfile(42L)).thenReturn(
                new CustomerRecommendationProfile(
                        42L,
                        Set.of(501L),
                        Set.of(2L),
                        Set.of(),
                        false,
                        false,
                        Set.of(2L),
                        Set.of(1L)
                )
        );
        when(recommendationQueryRepository.findAllBundleCompositionByProductId()).thenReturn(Map.of(
                5L, new BundleComposition(false, true, Set.of(501L), Set.of(2L))
        ));
        when(recommendationQueryRepository.findPublishedLedStockByProductId()).thenReturn(Map.of(
                1L, 10L,
                6L, 0L
        ));
        when(recommendationQueryRepository.findAllPublishedSalesCounts()).thenReturn(Map.of(
                3L, 5L,
                4L, 5L
        ));
        when(recommendationQueryRepository.findCoPurchasedProductCounts(anyCollection())).thenReturn(Map.of());

        List<RecommendedProductResponse> recommendations = cartRecommendationsUseCase.execute(42L, List.of(1L), 8);

        // Excluded: 1 (in cart), 2 (owned char), 5 (bundle with owned char 501), 6 (out-of-stock LED)
        assertThat(recommendations)
                .extracting(RecommendedProductResponse::productId)
                .containsExactly(3L, 4L);
        assertThat(recommendations.get(0).reason()).isNotBlank();
    }

    @Test
    @DisplayName("Cart recommendations suggest LED hardware when customer has character in cart and no LED device")
    void cartRecommendations_suggestsLedWhenCustomerHasOnlyCharacter() {
        ProductEntity charInCart = product(2L, "Capybara", ProductType.CHARACTER, "30000.00", Set.of());
        ProductEntity inStockLed = product(1L, "Lumintra Matrix 64x64 Pro", ProductType.LED, "250000.00", Set.of());
        ProductEntity anotherChar = product(3L, "Heo Hồng", ProductType.CHARACTER, "25000.00", Set.of());

        when(productRepository.findAllWithTagsByStatus(ProductStatus.PUBLISHED))
                .thenReturn(List.of(charInCart, inStockLed, anotherChar));
        when(recommendationQueryRepository.loadCustomerRecommendationProfile(99L))
                .thenReturn(new CustomerRecommendationProfile(
                        99L, Set.of(), Set.of(), Set.of(), false, false, Set.of(), Set.of(2L)
                ));
        when(recommendationQueryRepository.findAllBundleCompositionByProductId()).thenReturn(Map.of());
        when(recommendationQueryRepository.findPublishedLedStockByProductId()).thenReturn(Map.of(1L, 8L));
        when(recommendationQueryRepository.findAllPublishedSalesCounts()).thenReturn(Map.of());
        when(recommendationQueryRepository.findCoPurchasedProductCounts(anyCollection())).thenReturn(Map.of());

        List<RecommendedProductResponse> recommendations = cartRecommendationsUseCase.execute(99L, List.of(2L), 8);

        assertThat(recommendations.get(0).productId()).isEqualTo(1L);
        assertThat(recommendations.get(0).reason()).contains("LED");
    }

    @Test
    @DisplayName("Controller routes best-sellers, new-led-arrivals, and requires customer auth for cart recommendations")
    void controllerEndpointsWork() throws Exception {
        GetBestSellingProductsUseCase bestMock = org.mockito.Mockito.mock(GetBestSellingProductsUseCase.class);
        GetNewLedArrivalsUseCase ledMock = org.mockito.Mockito.mock(GetNewLedArrivalsUseCase.class);
        GetCartRecommendationsUseCase cartMock = org.mockito.Mockito.mock(GetCartRecommendationsUseCase.class);

        StoreRecommendationController controller = new StoreRecommendationController(bestMock, ledMock, cartMock);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(tracer))
                .build();

        RecommendedProductResponse sample = RecommendedProductResponse.builder()
                .productId(1L)
                .productName("Lumintra Matrix 64x64 Pro")
                .productType(ProductType.LED)
                .basePrice(new BigDecimal("250000.00"))
                .soldCount(12)
                .rank(1)
                .reason("Top #1 bán chạy")
                .tags(List.of())
                .galleryUrls(List.of())
                .build();

        when(bestMock.execute(8)).thenReturn(List.of(sample));
        when(ledMock.execute(5)).thenReturn(List.of(sample));
        when(cartMock.execute(any(), any(), any())).thenReturn(List.of(sample));

        mockMvc.perform(get("/api/store/products/best-sellers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productId").value(1))
                .andExpect(jsonPath("$.data[0].rank").value(1))
                .andExpect(jsonPath("$.data[0].soldCount").value(12));

        mockMvc.perform(get("/api/store/products/new-led-arrivals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productId").value(1));

        // Guest (unauthenticated) must be rejected with 401
        mockMvc.perform(get("/api/store/products/recommendations/cart"))
                .andExpect(status().isUnauthorized());

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "42", null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        mockMvc.perform(get("/api/store/products/recommendations/cart")
                        .param("cartProductIds", "1,4")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productId").value(1));

        verify(cartMock).execute(42L, List.of(1L, 4L), 8);
    }

    private ProductEntity product(Long id, String name, ProductType type, String price, Set<TagEntity> tags) {
        return ProductEntity.of(
                id, name, type, new BigDecimal(price), "desc",
                "https://cdn.lumintra.shop/p/" + id + ".png", List.of(), ProductStatus.PUBLISHED, tags, Instant.now());
    }

    private TagEntity tag(Long id, String name) {
        TagEntity entity = TagEntity.create(name, name);
        ReflectionTestUtils.setField(entity, "tagId", id);
        return entity;
    }
}
