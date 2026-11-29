package com.lumintra.backend.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterVersionEntity;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterVersionRepository;
import com.lumintra.backend.store.api.request.ProductFilterRequest;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ManagedBundleRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductPriceRangeRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductSpecifications;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductStatusCountRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductTagCountRow;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductTypeCountRow;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/** PERF-09 / PERF-15: catalog search, multi-tag filter, sort, facets and management counts on H2. */
@DataJpaTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:perf_store_query_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
            "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
            "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = StoreCatalogQueryTest.Config.class)
class StoreCatalogQueryTest {

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {ProductEntity.class, CharacterVersionEntity.class})
    @EnableJpaRepositories(basePackageClasses = {ProductRepository.class, CharacterVersionRepository.class})
    static class Config {}

    @Autowired private EntityManager em;
    @Autowired private ProductRepository products;
    @Autowired private ManagedBundleRepository bundles;

    private ProductEntity samurai;
    private ProductEntity neonCity;
    private ProductEntity matrix;
    private ProductEntity bundleProduct;

    @BeforeEach
    void seed() {
        TagEntity cyberpunk = TagEntity.create("Cyberpunk", null);
        TagEntity anime = TagEntity.create("Anime", null);
        TagEntity hardware = TagEntity.create("Hardware", null);
        em.persist(cyberpunk);
        em.persist(anime);
        em.persist(hardware);

        samurai = product("Samurai Cat", ProductType.CHARACTER, "50000", "100% handmade", ProductStatus.PUBLISHED, Set.of(anime));
        neonCity = product("Neon City", ProductType.CHARACTER, "80000", "rainy night", ProductStatus.PUBLISHED, Set.of(cyberpunk, anime));
        matrix = product("LED Matrix", ProductType.LED, "900000", "64x32 panel", ProductStatus.PUBLISHED, Set.of(hardware, cyberpunk));
        product("Draft Bot", ProductType.CHARACTER, "10000", "samurai draft", ProductStatus.UNPUBLISHED, Set.of(anime));
        bundleProduct = product("Starter Combo", ProductType.BUNDLE, "950000", null, ProductStatus.ARCHIVED, Set.of());
        em.flush();
    }

    private ProductEntity product(String name, ProductType type, String price, String description,
                                  ProductStatus status, Set<TagEntity> tags) {
        ProductEntity entity = ProductEntity.create(name, type, new BigDecimal(price), description,
                "thumb-" + name + ".png", List.of(), status, new java.util.HashSet<>(tags));
        em.persist(entity);
        return entity;
    }

    private List<String> names(ProductFilterRequest request) {
        Page<ProductEntity> page = products.findAll(ProductSpecifications.withFilter(request),
                PageRequest.of(request.page(), request.size(), ProductSpecifications.toSort(request.sort())));
        return page.getContent().stream().map(ProductEntity::getProductName).toList();
    }

    private static ProductFilterRequest request(List<String> tags, String q, String sort) {
        return new ProductFilterRequest(null, null, tags, q, null, null, sort, 0, 20);
    }

    @Test
    @DisplayName("PERF-09 UTCID01 [N]: tags keep products carrying ANY tag, once each, case-insensitively")
    void tags_matchAny() {
        assertThat(names(request(List.of("CYBERPUNK", "anime"), null, "name")))
                .containsExactly("LED Matrix", "Neon City", "Samurai Cat");
        assertThat(names(request(List.of("hardware"), null, null))).containsExactly("LED Matrix");
    }

    @Test
    @DisplayName("PERF-09 UTCID02 [N]: q searches name, description and tag names of published products only")
    void q_searchesNameDescriptionAndTags() {
        assertThat(names(request(null, "samurai", null))).containsExactly("Samurai Cat");
        assertThat(names(request(null, "RAINY", null))).containsExactly("Neon City");
        assertThat(names(request(null, "hardware", null))).containsExactly("LED Matrix");
    }

    @Test
    @DisplayName("PERF-09 UTCID03 [B]: LIKE wildcards in q are matched literally")
    void q_escapesWildcards() {
        assertThat(names(request(null, "100%", null))).containsExactly("Samurai Cat");
        assertThat(names(request(null, "_", null))).isEmpty();
    }

    @Test
    @DisplayName("PERF-09 UTCID04 [N]: sort orders by price and name")
    void sort_ordersResults() {
        assertThat(names(request(null, null, "priceAsc"))).containsExactly("Samurai Cat", "Neon City", "LED Matrix");
        assertThat(names(request(null, null, "priceDesc"))).containsExactly("LED Matrix", "Neon City", "Samurai Cat");
        assertThat(names(request(null, null, "nameDesc"))).containsExactly("Samurai Cat", "Neon City", "LED Matrix");
    }

    @Test
    @DisplayName("PERF-09 UTCID05 [N]: facets count published products per type, per tag and the price range")
    void facets_groupPublishedProducts() {
        assertThat(products.countFacetTypes(ProductStatus.PUBLISHED))
                .extracting(ProductTypeCountRow::productType, ProductTypeCountRow::total)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(ProductType.CHARACTER, 2L),
                        org.assertj.core.groups.Tuple.tuple(ProductType.LED, 1L));

        assertThat(products.countFacetTags(ProductStatus.PUBLISHED, EnumSet.of(ProductType.CHARACTER)))
                .extracting(ProductTagCountRow::name, ProductTagCountRow::total)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("Anime", 2L),
                        org.assertj.core.groups.Tuple.tuple("Cyberpunk", 1L));

        ProductPriceRangeRow all = products.findFacetPriceRange(ProductStatus.PUBLISHED, EnumSet.allOf(ProductType.class));
        assertThat(all.total()).isEqualTo(3L);
        assertThat(all.minPrice()).isEqualByComparingTo("50000");
        assertThat(all.maxPrice()).isEqualByComparingTo("900000");

        ProductPriceRangeRow none = products.findFacetPriceRange(ProductStatus.PUBLISHED, EnumSet.of(ProductType.SUBSCRIPTION));
        assertThat(none.total()).isZero();
        assertThat(none.minPrice()).isNull();
    }

    @Test
    @DisplayName("PERF-15 UTCID06 [N]: management status counts cover every status of the given types")
    void statusCounts_groupByStatus() {
        assertThat(products.countByStatusForTypes(EnumSet.of(ProductType.CHARACTER)))
                .extracting(ProductStatusCountRow::status, ProductStatusCountRow::total)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(ProductStatus.PUBLISHED, 2L),
                        org.assertj.core.groups.Tuple.tuple(ProductStatus.UNPUBLISHED, 1L));
        assertThat(products.countByStatusForTypes(EnumSet.allOf(ProductType.class)))
                .extracting(ProductStatusCountRow::total)
                .containsExactlyInAnyOrder(3L, 1L, 1L);
    }

    @Test
    @DisplayName("PERF-15 UTCID07 [N]: managed bundle rows carry the linked product thumbnail and update time")
    void managedBundles_includeProductThumbnail() {
        em.persist(BundleEntity.create(bundleProduct.getProductId(), "Starter", null, null, null, "PUBLISHED", null, null));
        em.persist(BundleEntity.create(999_999L, "Orphan", null, null, null, "PUBLISHED", null, null));
        em.flush();

        var rows = bundles.list(null, PageRequest.of(0, 10)).getContent();
        var linked = rows.stream().filter(row -> row.bundleName().equals("Starter")).findFirst().orElseThrow();
        assertThat(linked.thumbnailUrl()).isEqualTo("thumb-Starter Combo.png");
        assertThat(linked.updatedAt()).isNotNull();
        var orphan = rows.stream().filter(row -> row.bundleName().equals("Orphan")).findFirst().orElseThrow();
        assertThat(orphan.thumbnailUrl()).isNull();
    }
}
