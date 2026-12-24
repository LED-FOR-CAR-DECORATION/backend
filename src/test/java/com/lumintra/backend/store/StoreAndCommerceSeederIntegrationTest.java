package com.lumintra.backend.store;

import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.character.infrastructure.persistence.CharacterCreationServiceImpl;
import com.lumintra.backend.character.infrastructure.persistence.CharacterLookupServiceImpl;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterRepository;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterVersionRepository;
import com.lumintra.backend.commerce.infrastructure.bootstrap.CommerceDataSeeder;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.CustomerSubscriptionEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderItemEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OwnedCharacterEntity;
import com.lumintra.backend.commerce.domain.model.PaymentStatus;
import com.lumintra.backend.commerce.domain.model.OrderType;
import com.lumintra.backend.store.domain.model.BundleItemType;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.OrderDeliveryEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.entity.PaymentTransactionEntity;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CartItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CartRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.CustomerSubscriptionRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderDeliveryRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderItemRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OrderRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.OwnedCharacterRepository;
import com.lumintra.backend.commerce.infrastructure.persistence.repository.PaymentTransactionRepository;
import com.lumintra.backend.device.infrastructure.persistence.LedModelCreationServiceImpl;
import com.lumintra.backend.device.infrastructure.persistence.LedModelLookupServiceImpl;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.store.infrastructure.bootstrap.StoreDataSeeder;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheEvictor;
import com.lumintra.backend.store.infrastructure.persistence.BundleLookupServiceImpl;
import com.lumintra.backend.store.infrastructure.persistence.ProductLookupServiceImpl;
import com.lumintra.backend.store.infrastructure.persistence.SubscriptionLookupServiceImpl;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleItemRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.TagRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:seeder_int_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.seed.test-customer-email=customer123@gmail.com"
})
@ActiveProfiles("test")
@Import({
        StoreDataSeeder.class,
        CommerceDataSeeder.class,
        StoreCacheEvictor.class,
        NoOpCacheManager.class,
        BundleLookupServiceImpl.class,
        ProductLookupServiceImpl.class,
        SubscriptionLookupServiceImpl.class,
        LedModelCreationServiceImpl.class,
        LedModelLookupServiceImpl.class,
        CharacterCreationServiceImpl.class,
        CharacterLookupServiceImpl.class
})
class StoreAndCommerceSeederIntegrationTest {

    @Autowired
    private StoreDataSeeder storeDataSeeder;

    @Autowired
    private CommerceDataSeeder commerceDataSeeder;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private LedModelRepository ledModelRepository;

    @Autowired
    private CharacterRepository characterRepository;

    @Autowired
    private CharacterVersionRepository characterVersionRepository;

    @Autowired
    private CharacterLookupService characterLookupService;

    @Autowired
    private BundleRepository bundleRepository;

    @Autowired
    private BundleItemRepository bundleItemRepository;

    @Autowired
    private SubscriptionDetailRepository subscriptionDetailRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private PaymentTransactionRepository paymentTransactionRepository;

    @Autowired
    private CustomerSubscriptionRepository customerSubscriptionRepository;

    @Autowired
    private OwnedCharacterRepository ownedCharacterRepository;

    @Autowired
    private OrderDeliveryRepository orderDeliveryRepository;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @MockitoBean
    private CustomerLookupService customerLookupService;

    @MockitoBean
    private EmployeeLookupService employeeLookupService;

    @Test
    @DisplayName("N: StoreDataSeeder feeds real persisted products, models, and character versions into CommerceDataSeeder idempotently")
    void storeThenCommerceSeeder_populatesLinkedCatalogAndCommerceDataIdempotently() {
        CustomerProfileSnapshot customer = new CustomerProfileSnapshot(
                42L, "Nguyen Van A", "0901234567", "customer123@gmail.com");
        given(customerLookupService.findProfileByEmail("customer123@gmail.com"))
                .willReturn(Optional.of(customer));
        given(employeeLookupService.findActiveDesigners())
                .willReturn(List.of(new EmployeeProfileSnapshot(77L, "Nhà thiết kế", "designer@lumintra.com")));

        DefaultApplicationArguments args = new DefaultApplicationArguments();
        storeDataSeeder.run(args);
        commerceDataSeeder.run(args);

        // Verify store catalog counts
        assertThat(tagRepository.count()).isEqualTo(12);
        assertThat(productRepository.count()).isEqualTo(21);
        assertThat(ledModelRepository.count()).isEqualTo(3);
        assertThat(characterRepository.count()).isEqualTo(13);
        assertThat(characterRepository.findAll())
                .allSatisfy(character -> assertThat(character.getCreatorEmployeeId()).isEqualTo(77L));
        assertThat(characterVersionRepository.count()).isEqualTo(13);
        assertThat(bundleRepository.count()).isEqualTo(2);
        assertThat(bundleItemRepository.count()).isEqualTo(6);
        assertThat(subscriptionDetailRepository.count()).isEqualTo(3);

        ProductEntity ledPro = productRepository.findFirstByProductName(StoreDataSeeder.PRODUCT_LED_PRO).orElseThrow();
        ProductEntity ledCompact = productRepository.findFirstByProductName(StoreDataSeeder.PRODUCT_LED_COMPACT).orElseThrow();
        ProductEntity charFirst = productRepository.findFirstByProductName(StoreDataSeeder.PRODUCT_CHAR_01).orElseThrow();
        ProductEntity charLast = productRepository.findFirstByProductName(StoreDataSeeder.PRODUCT_CHAR_13).orElseThrow();
        ProductEntity subStandard = productRepository.findFirstByProductName(StoreDataSeeder.PRODUCT_SUB_STANDARD_30D).orElseThrow();
        assertThat(subStandard.getBasePrice()).isEqualByComparingTo("399999.00");

        // Verify no shopping cart items are seeded for customers
        assertThat(cartRepository.count()).isZero();
        assertThat(cartItemRepository.count()).isZero();

        // Verify orders & order items reference real seeded products across multiple months + December daily
        java.time.LocalDate todayVn = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        int maxDecDay = todayVn.getMonthValue() == 12
                ? todayVn.getDayOfMonth()
                : java.time.YearMonth.of(todayVn.getYear(), 12).lengthOfMonth();
        int expectedOrders = 37 + (maxDecDay * 2);

        List<OrderEntity> orders = orderRepository.findAll();
        assertThat(orders).hasSize(expectedOrders);
        assertThat(paymentTransactionRepository.count()).isEqualTo(expectedOrders);

        Set<Long> allSeededProductIds = productRepository.findAll().stream()
                .map(ProductEntity::getProductId)
                .collect(java.util.stream.Collectors.toSet());
        List<OrderItemEntity> orderItems = orderItemRepository.findAll();
        assertThat(orderItems).isNotEmpty();
        assertThat(orderItems)
                .extracting(OrderItemEntity::getProductId)
                .allMatch(allSeededProductIds::contains);
        // With only primaryCustomer present, Combo 1/2 and their 5 reserved characters are excluded,
        // leaving 3 LEDs + 5 non-reserved characters (+ optional subscriptions) = 8 distinct products.
        assertThat(orderItems.stream().map(OrderItemEntity::getProductId).distinct().count())
                .isGreaterThanOrEqualTo(8);

        // Verify no non-LED item has qty > 1 and no duplicate digital product within completed customer orders
        Set<Long> physicalIds = Set.of(
                ledPro.getProductId(),
                ledCompact.getProductId(),
                productRepository.findFirstByProductName(StoreDataSeeder.PRODUCT_LED_MINI).orElseThrow().getProductId()
        );
        assertThat(orderItems)
                .filteredOn(item -> !physicalIds.contains(item.getProductId()))
                .allSatisfy(item -> assertThat(item.getQuantity()).isEqualTo(1));

        // Verify subscription and owned characters reference real seeded records without duplicates
        List<CustomerSubscriptionEntity> subscriptions = customerSubscriptionRepository.findAll();
        assertThat(subscriptions).hasSize(1);
        assertThat(subscriptions.get(0).getProductId()).isEqualTo(subStandard.getProductId());

        Long ownedLastVersionId = characterLookupService.findVersionIdByProductId(charLast.getProductId())
                .orElseThrow();
        List<OwnedCharacterEntity> ownedCharacters = ownedCharacterRepository.findAll();
        assertThat(ownedCharacters).isNotEmpty();
        assertThat(ownedCharacters)
                .extracting(OwnedCharacterEntity::getVersionId)
                .contains(ownedLastVersionId);
        // Combo 1's characters (Heo Hồng Pixel Retro) must remain unowned for primary customer demo
        Long charFirstVersionId = characterLookupService.findVersionIdByProductId(charFirst.getProductId())
                .orElseThrow();
        assertThat(ownedCharacters)
                .filteredOn(oc -> Long.valueOf(42L).equals(oc.getCustomerId()))
                .extracting(OwnedCharacterEntity::getVersionId)
                .doesNotContain(charFirstVersionId);

        // Re-running both seeders must remain strictly idempotent
        long expectedOwnedCount = ownedCharacters.size();
        storeDataSeeder.run(args);
        commerceDataSeeder.run(args);

        assertThat(tagRepository.count()).isEqualTo(12);
        assertThat(productRepository.count()).isEqualTo(21);
        assertThat(ledModelRepository.count()).isEqualTo(3);
        assertThat(characterVersionRepository.count()).isEqualTo(13);
        assertThat(bundleRepository.count()).isEqualTo(2);
        assertThat(bundleItemRepository.count()).isEqualTo(6);
        assertThat(subscriptionDetailRepository.count()).isEqualTo(3);
        assertThat(cartRepository.count()).isZero();
        assertThat(cartItemRepository.count()).isZero();
        assertThat(orderRepository.count()).isEqualTo(expectedOrders);
        assertThat(paymentTransactionRepository.count()).isEqualTo(expectedOrders);
        assertThat(customerSubscriptionRepository.count()).isEqualTo(1);
        assertThat(ownedCharacterRepository.count()).isEqualTo(expectedOwnedCount);
    }

    @Test
    @DisplayName("N: Seeded orders of every customer follow the checkout, payment, delivery and ownership rules")
    void seededOrders_areBelievable() {
        given(employeeLookupService.findActiveDesigners())
                .willReturn(List.of(new EmployeeProfileSnapshot(77L, "Nhà thiết kế", "designer@lumintra.com")));
        List<String> emails = List.of("customer123@gmail.com", "minhanh.nguyen@gmail.com",
                "quocbao.tran@gmail.com", "thaovy.le@gmail.com");
        for (int i = 0; i < emails.size(); i++) {
            given(customerLookupService.findProfileByEmail(emails.get(i))).willReturn(Optional.of(
                    new CustomerProfileSnapshot(42L + i, "Khách " + i, "090123456" + i, emails.get(i))));
        }
        DefaultApplicationArguments args = new DefaultApplicationArguments();
        storeDataSeeder.run(args);
        commerceDataSeeder.run(args);
        entityManager.flush();
        entityManager.clear();

        java.time.Instant now = java.time.Instant.now();
        Map<Long, ProductEntity> products = productRepository.findAll().stream()
                .collect(Collectors.toMap(ProductEntity::getProductId, product -> product));
        Map<Long, OrderDeliveryEntity> deliveries = orderDeliveryRepository.findAll().stream()
                .collect(Collectors.toMap(delivery -> delivery.getOrder().getOrderId(), delivery -> delivery));
        Map<Long, PaymentTransactionEntity> payments = paymentTransactionRepository.findAll().stream()
                .collect(Collectors.toMap(PaymentTransactionEntity::getOrderId, payment -> payment));
        Map<Long, List<OrderItemEntity>> items = orderItemRepository.findAll().stream()
                .collect(Collectors.groupingBy(item -> item.getOrder().getOrderId()));
        Set<Long> productsOfLedBundles = bundleItemRepository.findAll().stream()
                .filter(item -> item.getItemType() == BundleItemType.LED)
                .map(item -> item.getBundle().getProductId())
                .collect(Collectors.toSet());
        Set<String> digitalPurchases = new java.util.HashSet<>();

        for (OrderEntity order : orderRepository.findAll()) {
            Long id = order.getOrderId();
            PaymentTransactionEntity payment = payments.get(id);
            assertThat(order.getCreatedAt()).as("order %d", id).isBefore(now);
            assertThat(payment.getAmount()).as("order %d", id).isEqualByComparingTo(order.getTotalAmount());
            assertThat(payment.getCreatedAt()).as("order %d", id).isBetween(order.getCreatedAt(), now);
            boolean paid = payment.getStatus() == PaymentStatus.SUCCESS;
            if (paid) {
                assertThat(payment.getPaidAt()).as("order %d", id).isBetween(payment.getCreatedAt(), now);
            } else {
                assertThat(payment.getPaidAt()).as("order %d", id).isNull();
            }

            Set<ProductType> types = items.get(id).stream()
                    .map(item -> products.get(item.getProductId()).getProductType())
                    .collect(Collectors.toSet());
            OrderType expectedType = types.size() > 1 ? OrderType.MIXED : switch (types.iterator().next()) {
                case LED -> OrderType.PHYSICAL;
                case CHARACTER -> OrderType.DIGITAL;
                case BUNDLE -> OrderType.BUNDLE;
                case SUBSCRIPTION -> OrderType.SUBSCRIPTION;
            };
            assertThat(order.getOrderType()).as("order %d", id).isEqualTo(expectedType);

            OrderDeliveryEntity delivery = deliveries.get(id);
            boolean hasLed = types.contains(ProductType.LED) || items.get(id).stream()
                    .anyMatch(item -> productsOfLedBundles.contains(item.getProductId()));
            assertThat(delivery != null).as("order %d is delivered only with an LED", id).isEqualTo(hasLed);
            if (delivery != null && delivery.getDeliveredAt() != null) {
                assertThat(delivery.getDeliveredAt()).as("order %d", id).isBetween(payment.getPaidAt(), now);
            }
            if (paid) {
                for (OrderItemEntity item : items.get(id)) {
                    ProductType type = products.get(item.getProductId()).getProductType();
                    if (type == ProductType.CHARACTER || type == ProductType.BUNDLE) {
                        assertThat(digitalPurchases.add(order.getCustomerId() + ":" + item.getProductId()))
                                .as("customer %d buys product %d once", order.getCustomerId(), item.getProductId())
                                .isTrue();
                    }
                }
            }
        }

        assertThat(ownedCharacterRepository.findAll())
                .extracting(owned -> owned.getCustomerId() + ":" + owned.getVersionId())
                .doesNotHaveDuplicates();
        assertThat(customerSubscriptionRepository.findAll()).isNotEmpty().allSatisfy(subscription -> {
            assertThat(products.get(subscription.getProductId()).getProductType()).isEqualTo(ProductType.SUBSCRIPTION);
            assertThat(subscription.getActivatedAt()).isBefore(now);
        });
        assertThat(products.values()).allSatisfy(product -> assertThat(product.getReviewVideoUrl() != null)
                .isEqualTo(product.getProductType() == ProductType.LED));
    }
}
