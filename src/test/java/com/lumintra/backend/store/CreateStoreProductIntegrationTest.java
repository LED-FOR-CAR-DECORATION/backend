package com.lumintra.backend.store;

import static org.assertj.core.api.Assertions.*;

import com.lumintra.backend.character.domain.model.CharacterType;
import com.lumintra.backend.character.infrastructure.persistence.CharacterProductLinkServiceImpl;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterEntity;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterVersionEntity;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.LedModelCreationServiceImpl;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.shared.exception.store.StoreProductReferenceException;
import com.lumintra.backend.shared.exception.store.StoreProductReferenceException.Reason;
import com.lumintra.backend.store.api.request.CreateStoreProductRequest;
import com.lumintra.backend.store.application.CreateStoreProductUseCase;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.persistence.ProductLookupServiceImpl;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@DataJpaTest(
        properties = {
            "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
            "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = CreateStoreProductIntegrationTest.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CreateStoreProductIntegrationTest {
    @Configuration(proxyBeanMethods = false)
    @EntityScan(
            basePackageClasses = {
                ProductEntity.class,
                CharacterVersionEntity.class,
                LedModelEntity.class
            })
    @EnableJpaRepositories(
            basePackageClasses = {
                ProductRepository.class,
                CharacterVersionRepository.class,
                LedModelRepository.class
            })
    @Import({
        CreateStoreProductUseCase.class,
        CharacterProductLinkServiceImpl.class,
        ProductLookupServiceImpl.class,
        LedModelCreationServiceImpl.class
    })
    static class Config {}

    @Autowired CreateStoreProductUseCase useCase;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EntityManager em;
    @Autowired ProductRepository products;
    @Autowired CharacterVersionRepository versions;
    @Autowired LedModelRepository ledModels;

    @Test
    void designerDraftUsesZeroPriceAndCanOnlyLinkAnOwnedVersion() {
        long versionId = new TransactionTemplate(transactions).execute(tx -> {
            var character = CharacterEntity.create(42L, "Designer draft", null);
            em.persist(character);
            var version = CharacterVersionEntity.create(character, null, 1, null, null, true);
            em.persist(version);
            return version.getVersionId();
        });

        var draft = request(ProductType.CHARACTER, null, versionId, null);
        long before = products.count();
        assertThatThrownBy(() -> useCase.submitDesignerDraft(draft, 43L)).isInstanceOf(AccessDeniedException.class);
        assertThat(products.count()).isEqualTo(before);
        assertThat(versions.findById(versionId).orElseThrow().getProductId()).isNull();

        var result = useCase.submitDesignerDraft(draft, 42L);
        assertThat(result.basePrice()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.status()).isEqualTo(ProductStatus.UNPUBLISHED);
        assertThat(versions.findById(versionId).orElseThrow().getProductId()).isEqualTo(result.productId());
    }

    @Test
    void rejectsCommissionCharacterForStoreProductAndDesignerDraft() {
        long versionId = new TransactionTemplate(transactions).execute(tx -> {
            var character = CharacterEntity.create(42L, "Commission art", null, CharacterType.COMMISSION, 105L);
            em.persist(character);
            var version = CharacterVersionEntity.create(character, null, 1, null, null, true);
            em.persist(version);
            return version.getVersionId();
        });

        var draft = request(ProductType.CHARACTER, null, versionId, null);
        long before = products.count();
        assertThatThrownBy(() -> useCase.submitDesignerDraft(draft, 42L))
                .isInstanceOfSatisfying(
                        StoreProductReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo(Reason.CHARACTER_TYPE_NOT_ALLOWED_FOR_STORE));
        assertThatThrownBy(() -> useCase.execute(request(ProductType.CHARACTER, null, versionId, null)))
                .isInstanceOfSatisfying(
                        StoreProductReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo(Reason.CHARACTER_TYPE_NOT_ALLOWED_FOR_STORE));
        assertThat(products.count()).isEqualTo(before);
        assertThat(versions.findById(versionId).orElseThrow().getProductId()).isNull();
    }

    @Test
    void createsUnpublishedLedWithExistingTagsAndLinkedModel() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        tx -> {
                            var tag = TagEntity.create("Hardware", null);
                            em.persist(tag);
                            var existing = ledModels.saveAndFlush(LedModelEntity.createStandalone(
                                    "LED board", 32, 32, Map.of("widthPx", 32, "heightPx", 32), 10L));
                            var result =
                                    useCase.execute(new CreateStoreProductRequest(
                                            "Product", ProductType.LED, BigDecimal.ZERO, null, null, null,
                                            List.of(tag.getTagId(), tag.getTagId()), null, null,
                                            existing.getModelId(), null));

                            em.flush();
                            em.clear();
                            var stored = em.find(ProductEntity.class, result.productId());
                            var model = ledModels.findByProductId(result.productId()).orElseThrow();
                            assertThat(stored.getStatus()).isEqualTo(ProductStatus.UNPUBLISHED);
                            assertThat(stored.getTags())
                                    .extracting(TagEntity::getTagId)
                                    .containsExactly(tag.getTagId());
                            assertThat(model.getProductId()).isEqualTo(result.productId());
                            assertThat(model.getModelName()).isEqualTo("LED board");
                            assertThat(model.getStockQuantity()).isEqualTo(10);
                            assertThat(result.ledDetails().modelId()).isEqualTo(model.getModelId());
                            tx.setRollbackOnly();
                        });
    }

    @Test
    void supportsLedWithoutModelAndLinksCharacterVersion() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        tx -> {
                            var led = useCase.execute(request(ProductType.LED, null, null, null));
                            assertThat(ledModels.findByProductId(led.productId())).isEmpty();

                            var character = CharacterEntity.create(null, "Demo art", null);
                            em.persist(character);
                            var version =
                                    CharacterVersionEntity.create(
                                            character,
                                            null,
                                            1,
                                            "https://example.test/preview.gif",
                                            null,
                                            true);
                            em.persist(version);
                            var result =
                                    useCase.execute(
                                            request(
                                                    ProductType.CHARACTER,
                                                    null,
                                                    version.getVersionId(),
                                                    null));
                            em.flush();
                            em.clear();
                            assertThat(
                                            versions.findById(version.getVersionId())
                                                    .orElseThrow()
                                                    .getProductId())
                                    .isEqualTo(result.productId());
                            assertThat(result.status()).isEqualTo(ProductStatus.UNPUBLISHED);
                            assertThatThrownBy(
                                            () ->
                                                    useCase.execute(
                                                            request(
                                                                    ProductType.CHARACTER,
                                                                    null,
                                                                    version.getVersionId(),
                                                                    null)))
                                    .isInstanceOfSatisfying(
                                            StoreProductReferenceException.class,
                                            ex ->
                                                    assertThat(ex.getReason())
                                                            .isEqualTo(
                                                                    Reason
                                                                            .CHARACTER_VERSION_ALREADY_LINKED));
                            tx.setRollbackOnly();
                        });
    }

    @Test
    void rollsBackProductWhenCharacterVersionIsMissing() {
        long before = products.count();
        assertThatThrownBy(
                        () ->
                                useCase.execute(
                                        request(ProductType.CHARACTER, null, Long.MAX_VALUE, null)))
                .isInstanceOfSatisfying(
                        StoreProductReferenceException.class,
                        ex ->
                                assertThat(ex.getReason())
                                        .isEqualTo(Reason.CHARACTER_VERSION_NOT_FOUND));
        assertThat(products.count()).isEqualTo(before);
    }

    @Test
    void rejectsUnknownTagsBeforeCreation() {
        long before = products.count();
        assertThatThrownBy(
                        () ->
                                useCase.execute(
                                        request(
                                                ProductType.LED,
                                                List.of(Long.MAX_VALUE),
                                                null,
                                                null)))
                .isInstanceOfSatisfying(
                        StoreProductReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo(Reason.TAG_NOT_FOUND));
        assertThat(products.count()).isEqualTo(before);
    }

    @Test
    void linksExistingStandaloneLedModelAndRejectsDuplicateLink() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        tx -> {
                            var standalone = LedModelEntity.createStandalone(
                                    "Warehouse Matrix 64x64",
                                    64,
                                    64,
                                    Map.of("widthPx", 64, "heightPx", 64),
                                    25L);
                            ledModels.saveAndFlush(standalone);
                            long modelId = standalone.getModelId();

                            var result = useCase.execute(new CreateStoreProductRequest(
                                    "Store Matrix 64x64",
                                    ProductType.LED,
                                    new BigDecimal("1490000.00"),
                                    "Linked warehouse LED",
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    modelId,
                                    " https://youtu.be/3AVt0jK6KXk?t=5 "));
                            em.flush();
                            em.clear();

                            var updatedModel = ledModels.findById(modelId).orElseThrow();
                            assertThat(updatedModel.getProductId()).isEqualTo(result.productId());
                            assertThat(ledModels.findByProductId(result.productId()))
                                    .isPresent()
                                    .get()
                                    .extracting(LedModelEntity::getModelId)
                                    .isEqualTo(modelId);
                            assertThat(result.reviewVideoUrl()).isEqualTo("https://www.youtube.com/watch?v=3AVt0jK6KXk");
                            assertThat(em.find(ProductEntity.class, result.productId()).getReviewVideoUrl())
                                    .isEqualTo("https://www.youtube.com/watch?v=3AVt0jK6KXk");
                            assertThat(result.ledDetails()).isNotNull();
                            assertThat(result.ledDetails().modelId()).isEqualTo(modelId);
                            assertThat(result.ledDetails().stockQuantity()).isEqualTo(25L);

                            assertThatThrownBy(() -> useCase.execute(new CreateStoreProductRequest(
                                    "Duplicate Link",
                                    ProductType.LED,
                                    BigDecimal.TEN,
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    modelId,
                                    null)))
                                    .isInstanceOfSatisfying(
                                            StoreProductReferenceException.class,
                                            ex -> assertThat(ex.getReason())
                                                    .isEqualTo(Reason.LED_MODEL_ALREADY_LINKED));
                            tx.setRollbackOnly();
                        });
    }

    @Test
    void rollsBackProductWhenLedModelIsMissing() {
        long before = products.count();
        assertThatThrownBy(() -> useCase.execute(new CreateStoreProductRequest(
                "Missing LED",
                ProductType.LED,
                BigDecimal.TEN,
                null,
                null,
                null,
                null,
                null,
                null,
                Long.MAX_VALUE,
                null)))
                .isInstanceOfSatisfying(
                        StoreProductReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo(Reason.LED_MODEL_NOT_FOUND));
        assertThat(products.count()).isEqualTo(before);
    }

    private CreateStoreProductRequest request(
            ProductType type,
            List<Long> tags,
            Long version,
            CreateStoreProductRequest.LedDetails details) {
        return new CreateStoreProductRequest(
                "Product", type, BigDecimal.ZERO, null, null, null, tags, version, details);
    }
}
