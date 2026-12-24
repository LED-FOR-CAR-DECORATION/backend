package com.lumintra.backend.store.infrastructure.bootstrap;

import com.lumintra.backend.character.domain.service.CharacterCreationService;
import com.lumintra.backend.character.domain.service.CharacterLookupService;
import com.lumintra.backend.device.domain.service.LedModelCreationService;
import com.lumintra.backend.device.domain.service.LedModelLookupService;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.infrastructure.caching.StoreCacheEvictor;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.BundleItemEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.SubscriptionDetailEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.TagEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleItemRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.BundleRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.SubscriptionDetailRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.TagRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Seeds representative store tags, LED hardware products, 13 character
 * products,
 * bundle combos, and subscription plans before {@code CommerceDataSeeder} runs.
 */
@Component
@Order(2)
@RequiredArgsConstructor
public class StoreDataSeeder implements ApplicationRunner {

        private static final Logger log = LoggerFactory.getLogger(StoreDataSeeder.class);

        public static final String TAG_MATRIX = "Tấm LED";
        public static final String TAG_CYBERPUNK = "Ánh sáng Neon";
        public static final String TAG_BUNDLE = "Bundle tiết kiệm";
        public static final String TAG_SUBSCRIPTION = "Gói hội viên";
        public static final String TAG_PIXEL_ART = "Tranh Pixel";
        public static final String TAG_ANIMAL = "Động vật";
        public static final String TAG_ANIME = "Anime";
        public static final String TAG_ANIMATED = "Ảnh động";
        public static final String TAG_CUTE = "Dễ thương";
        public static final String TAG_ZEN = "Thiền Nhật";
        public static final String TAG_HALLOWEEN = "Halloween";
        public static final String TAG_STATIC = "Ảnh tĩnh";

        public static final String PRODUCT_LED_PRO = "Tấm LED Lumintra 64x64 Cao Cấp";
        public static final String PRODUCT_LED_COMPACT = "Tấm LED Lumintra 64x32 Gọn Nhẹ";
        public static final String PRODUCT_LED_MINI = "Tấm LED Lumintra 32x16 Nhỏ Gọn";

        /** Placeholder until Lumintra has its own LED review; managers change it per product. */
        public static final String TEMPORARY_LED_REVIEW_VIDEO_URL = "https://www.youtube.com/watch?v=3AVt0jK6KXk";

        public static final String PRODUCT_CHAR_01 = "Heo Hồng Cổ Điển";
        public static final String PRODUCT_CHAR_02 = "Capybara Ôm Táo Đỏ";
        public static final String PRODUCT_CHAR_03 = "Mèo Tím Huyền Bí";
        public static final String PRODUCT_CHAR_04 = "Hoạt Ảnh Pixel Năng Động";
        public static final String PRODUCT_CHAR_05 = "Giờ Phiêu Lưu";
        public static final String PRODUCT_CHAR_06 = "Mặt Trăng Sau Dãy Núi";
        public static final String PRODUCT_CHAR_07 = "Thiếu Nữ Kimono Viết Thơ";
        public static final String PRODUCT_CHAR_08 = "Lâu Đài Ma Ám Halloween";
        public static final String PRODUCT_CHAR_09 = "Thế Giới Terraria";
        public static final String PRODUCT_CHAR_10 = "Sakura Miku Hoa Anh Đào";
        public static final String PRODUCT_CHAR_11 = "Tim Đập Bịch Bịch";
        public static final String PRODUCT_CHAR_12 = "Đêm Đầy Sao Tím";
        public static final String PRODUCT_CHAR_13 = "Đêm Đầy Sao";

        public static final String PRODUCT_BUNDLE_STARTER = "Bundle Khởi Đầu";
        public static final String PRODUCT_BUNDLE_ANIME_TRIO = "Bundle Bộ Ba Đêm Đầy Sao";
        public static final String PRODUCT_SUB_VIP = "Gói Nhân Vật";
        public static final String PRODUCT_SUB_STANDARD_30D = "Gói Tiêu Chuẩn";
        public static final String PRODUCT_SUB_PRO_30D = "Gói Mở Rộng";
        public static final String PRODUCT_SUB_ULTIMATE_LIFETIME = "Gói Cao Cấp";
        public static final String SUBSCRIPTION_PLAN_CODE_VIP = "VIP_LIFETIME";
        public static final String SUBSCRIPTION_PLAN_CODE_STANDARD_30D = "VIP_STANDARD_30D";
        public static final String SUBSCRIPTION_PLAN_CODE_PRO_30D = "VIP_PRO_30D";
        public static final String SUBSCRIPTION_PLAN_CODE_ULTIMATE_LIFETIME = "VIP_ULTIMATE_LIFETIME";

        private static final List<TagSeedSpec> TAG_SEEDS = List.of(
                        new TagSeedSpec(TAG_MATRIX, "Tấm LED hiển thị phần cứng"),
                        new TagSeedSpec(TAG_CYBERPUNK, "Phong cách hiện đại và ánh sáng neon nổi bật"),
                        new TagSeedSpec(TAG_BUNDLE, "Bundle kết hợp tấm LED và nhân vật hiển thị"),
                        new TagSeedSpec(TAG_SUBSCRIPTION, "Gói hội viên mở khóa quyền lợi"),
                        new TagSeedSpec(TAG_PIXEL_ART, "Tranh và hoạt ảnh pixel vẽ thủ công"),
                        new TagSeedSpec(TAG_ANIMAL, "Thú cưng và động vật đáng yêu"),
                        new TagSeedSpec(TAG_ANIME, "Nhân vật hoạt hình Nhật Bản nổi tiếng"),
                        new TagSeedSpec(TAG_ANIMATED, "Hoạt ảnh động nhiều khung hình sống động"),
                        new TagSeedSpec(TAG_CUTE, "Phong cách dễ thương, màu dịu nhẹ và thư giãn"),
                        new TagSeedSpec(TAG_ZEN, "Không gian Nhật Bản và thiên nhiên yên bình"),
                        new TagSeedSpec(TAG_HALLOWEEN, "Chủ đề lễ hội hóa trang huyền bí"),
                        new TagSeedSpec(TAG_STATIC, "Ảnh tĩnh sắc nét, độ tương phản cao"));

        public static final List<CharacterSeedSpec> CHARACTER_SEEDS = List.of(
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_01,
                                        new BigDecimal("25000.00"),
                                        "Tranh pixel chú heo hồng má phấn cổ điển trên nền trời xanh cỏ non, đường nét rõ ràng và gam màu tươi sáng giúp hiển thị nổi bật trên tấm LED gắn kính sau ô tô cả ban ngày lẫn ban đêm. Đồng bộ nhanh qua ứng dụng Lumintra và tương thích mọi kích thước tấm LED kính xe.",
                                        "https://cdn.lumintra.shop/characters/seed/Con_lon.jpg",
                                        null,
                                        1,
                                        0,
                                        98131,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ANIMAL, TAG_CUTE, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_02,
                                        new BigDecimal("30000.00"),
                                        "Nhân vật pixel chú Capybara thư thái ôm trái táo đỏ rực rỡ, được cân chỉnh độ tương phản tối ưu để chiếu rõ nét xuyên qua phim cách nhiệt trên kính hậu ô tô. Mang lại cảm giác thân thiện, hài hước cho xe phía sau khi di chuyển trong phố đông.",
                                        "https://cdn.lumintra.shop/characters/seed/Capypara.jpg",
                                        null,
                                        1,
                                        0,
                                        77093,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ANIMAL, TAG_CUTE, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_03,
                                        new BigDecimal("35000.00"),
                                        "Tranh pixel chú mèo tím huyền bí với đôi mắt phát sáng sắc sảo trên nền đen sâu, hạn chế lóa nền và cực kỳ cuốn hút khi trình chiếu trên kính sau ô tô vào buổi tối. Cài đặt tức thì từ Thư viện Lumintra lên tấm LED qua Bluetooth.",
                                        "https://cdn.lumintra.shop/characters/seed/CON%20M%C3%88O%20T%C3%8DM.jpg",
                                        null,
                                        1,
                                        0,
                                        32123,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ANIMAL, TAG_CUTE, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_04,
                                        new BigDecimal("59000.00"),
                                        "Hoạt ảnh pixel động 12 khung hình chuyển động mượt mà với dải màu neon năng động, tạo điểm nhấn thu hút ánh nhìn trên tấm LED kính hậu ô tô. Vòng lặp liền mạch không giật khung, tối ưu tốc độ truyền Bluetooth từ ứng dụng Lumintra.",
                                        "https://cdn.lumintra.shop/characters/seed/GIF.gif",
                                        null,
                                        12,
                                        120,
                                        122839,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_CYBERPUNK, TAG_ANIMATED)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_05,
                                        new BigDecimal("49000.00"),
                                        "Tranh pixel chủ đề Giờ Phiêu Lưu giàu màu sắc và mảng khối tươi vui, hiển thị rõ chi tiết ngay cả ở khoảng cách nhìn từ xe phía sau. Phù hợp chủ xe yêu phong cách hoạt hình trẻ trung muốn làm mới kính sau mỗi ngày.",
                                        "https://cdn.lumintra.shop/characters/seed/GI%E1%BB%9C%20PHI%C3%8AU%20L%C6%AFU.png",
                                        null,
                                        1,
                                        0,
                                        461681,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_CUTE, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_06,
                                        new BigDecimal("45000.00"),
                                        "Khung cảnh pixel ánh trăng dịu sáng phía sau dãy núi tĩnh lặng, tông màu cân bằng giúp kính sau ô tô nổi bật đầy tinh tế mà không gây chói mắt xe đi sau vào ban đêm. Tương thích mượt mà với cả tấm LED 64×64 và 64×32.",
                                        "https://cdn.lumintra.shop/characters/seed/M%E1%BA%B6T%20TR%C4%82NG%20SAU%20D%C3%83Y%20N%C3%9AI.png",
                                        null,
                                        1,
                                        0,
                                        6973,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ZEN, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_07,
                                        new BigDecimal("55000.00"),
                                        "Hoạt ảnh GIF 4 khung hình thiếu nữ mặc kimono đỏ ngồi viết thơ bên khung cửa sổ hướng về đỉnh Phú Sĩ thanh bình. Nhịp chuyển động chậm rãi đầy chất thiền Nhật Bản, hiển thị sắc nét và êm dịu trên tấm LED kính hậu ô tô.",
                                        "https://cdn.lumintra.shop/characters/seed/Haiku%20Day.gif",
                                        null,
                                        4,
                                        300,
                                        48715,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ANIME, TAG_ZEN, TAG_ANIMATED)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_08,
                                        new BigDecimal("55000.00"),
                                        "Hoạt ảnh GIF 4 khung hình đêm Halloween cổ điển với tòa lâu đài ánh cam rực rỡ, đèn bí ngô nhấp nháy và đàn dơi bay lượn trên nền trời đêm. Lý tưởng để trang trí kính sau ô tô dịp lễ hội với độ tương phản cao cực kỳ nổi bật.",
                                        "https://cdn.lumintra.shop/characters/seed/Haunted2026%20Halloween-Mansion.gif",
                                        null,
                                        4,
                                        200,
                                        76109,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_HALLOWEEN, TAG_ANIMATED)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_09,
                                        new BigDecimal("45000.00"),
                                        "Bức tranh pixel khung cảnh thế giới Terraria sinh động với tán cây xanh mướt và bầu trời cổ điển, giữ nguyên nét vẽ điểm ảnh sắc sảo khi chiếu lên tấm LED kính xe Lumintra. Thích hợp cho tín đồ game pixel muốn thể hiện cá tính trên xe.",
                                        "https://cdn.lumintra.shop/characters/seed/TERRARIA.png",
                                        null,
                                        1,
                                        0,
                                        7424,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_10,
                                        new BigDecimal("59000.00"),
                                        "Hoạt ảnh pixel Sakura Miku tông hồng hoa anh đào rạng rỡ kết hợp chi tiết trái anh đào tươi sáng trên nền trời xanh. Hiệu ứng chuyển động 2 khung hình nhẹ nhàng, dễ thương và dễ nhận diện ngay từ xa trên kính sau ô tô.",
                                        "https://cdn.lumintra.shop/characters/seed/Sakura%20Miku.gif",
                                        null,
                                        2,
                                        210,
                                        27548,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ANIME, TAG_CUTE, TAG_ANIMATED)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_11,
                                        new BigDecimal("39000.00"),
                                        "Biểu tượng trái tim pixel đỏ rực có viền sáng sắc nét, truyền tải thông điệp thân thiện và năng lượng tích cực tới các phương tiện di chuyển phía sau. Hiển thị rõ ràng ngay cả trên tấm LED kích thước nhỏ gắn góc kính xe.",
                                        "https://cdn.lumintra.shop/characters/seed/TIM%20%C4%90%E1%BA%ACP%20B%E1%BB%8ACH%20B%E1%BB%8ACH.png",
                                        null,
                                        1,
                                        0,
                                        10240,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_CUTE, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_12,
                                        new BigDecimal("49000.00"),
                                        "Khung cảnh bầu trời đêm đầy sao tông tím neon huyền ảo với các điểm sáng lấp lánh tương phản mạnh trên nền tối. Tối ưu cho màn hình LED gắn kính hậu ô tô, tạo hiệu ứng chiều sâu sang trọng khi chạy xe ban đêm.",
                                        "https://cdn.lumintra.shop/characters/seed/%C4%90%C3%8AM%20%C4%90%E1%BA%A6Y%20SAO%20T%C3%8DM.jpg",
                                        null,
                                        1,
                                        0,
                                        71137,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_CYBERPUNK, TAG_STATIC)),
                        new CharacterSeedSpec(
                                        PRODUCT_CHAR_13,
                                        new BigDecimal("49000.00"),
                                        "Bức tranh pixel bầu trời đêm đầy sao xanh thẫm yên bình và giàu chiều sâu, dịu mắt khi trình chiếu liên tục trên kính sau ô tô trong những chuyến đi đêm dài. Hỗ trợ đẩy nhanh lên mọi mẫu tấm LED Lumintra qua app điện thoại.",
                                        "https://cdn.lumintra.shop/characters/seed/%C4%90%C3%8AM%20%C4%90%E1%BA%A6Y%20SAO.jpg",
                                        null,
                                        1,
                                        0,
                                        68321,
                                        ProductStatus.PUBLISHED,
                                        List.of(TAG_PIXEL_ART, TAG_ZEN, TAG_STATIC)));

        private final TagRepository tagRepository;
        private final ProductRepository productRepository;
        private final BundleRepository bundleRepository;
        private final BundleItemRepository bundleItemRepository;
        private final SubscriptionDetailRepository subscriptionDetailRepository;
        private final LedModelCreationService ledModelCreationService;
        private final LedModelLookupService ledModelLookupService;
        private final CharacterCreationService characterCreationService;
        private final CharacterLookupService characterLookupService;
        private final EmployeeLookupService employeeLookupService;
        private final StoreCacheEvictor storeCacheEvictor;

        @Value("${app.seed.test-designer-email:}")
        private String designerEmail;

        @Override
        @Transactional
        public void run(ApplicationArguments args) {
                log.info("Checking database for base Store catalog seed data...");
                AtomicBoolean seededAny = new AtomicBoolean(false);

                Map<String, TagEntity> tagsByName = seedTags(seededAny);
                TagEntity matrixTag = tagsByName.get(TAG_MATRIX);
                TagEntity cyberpunkTag = tagsByName.get(TAG_CYBERPUNK);
                TagEntity bundleTag = tagsByName.get(TAG_BUNDLE);
                TagEntity subscriptionTag = tagsByName.get(TAG_SUBSCRIPTION);
                TagEntity animeTag = tagsByName.get(TAG_ANIME);
                TagEntity cuteTag = tagsByName.get(TAG_CUTE);

                seedLedProduct(
                                PRODUCT_LED_PRO,
                                new BigDecimal("250000.00"),
                                "Tấm LED ma trận 64×64 điểm ảnh (4.096 bóng LED RGB toàn dải) chuyên dụng dán kính sau hoặc kính hông ô tô SUV, MPV và sedan. Độ sáng cao 1.200 nits hiển thị rõ nét cả ban ngày xuyên qua phim cách nhiệt tối màu và tùy chỉnh dịu sáng ban đêm không gây chói xe phía sau. Kết nối Bluetooth & Wi-Fi qua ứng dụng Lumintra để đổi nhanh nhân vật pixel, ảnh động GIF, chữ chạy chào hỏi và tín hiệu cảm ơn; cấp nguồn 5V USB-C từ tẩu sạc ô tô với cáp dài 4m và lớp silicon bám kính không để lại keo.",
                                "https://cdn.lumintra.shop/store/products/led/Led_64_64.webp",
                                List.of("https://cdn.lumintra.shop/store/products/led/Led_64_64.webp"),
                                ProductStatus.PUBLISHED,
                                Set.of(matrixTag),
                                buildLedSpec(
                                                "64x64",
                                                "192 × 192 × 18 mm",
                                                "P3 (3 mm)",
                                                "5V / 3A USB-C (cắm tẩu sạc ô tô)",
                                                "Bluetooth BLE + Wi-Fi (hỗ trợ OTA)",
                                                1200,
                                                "Kính hậu hoặc kính hông sau ô tô (SUV, MPV, Sedan)",
                                                "Lớp dán silicon bám kính chịu nhiệt, tháo lắp không để lại keo",
                                                "Rõ nét xuyên phim cách nhiệt ban ngày, chỉnh dịu sáng chống chói ban đêm",
                                                "IP65 chống ẩm mặt LED, chịu nhiệt cabin -10°C đến 65°C",
                                                "Tấm LED 64×64, cáp nguồn USB-C dài 4m, bộ dán kính, hướng dẫn sử dụng"),
                                10L,
                                seededAny);

                long ledCompactModelId = seedLedProduct(
                                PRODUCT_LED_COMPACT,
                                new BigDecimal("190000.00"),
                                "Tấm LED ma trận khung ngang 64×32 điểm ảnh (tỷ lệ 2:1) tối ưu cho kính hậu ô tô sedan, hatchback và crossover, thiết kế mảnh gọn không cản tầm nhìn gương chiếu hậu. Hiển thị mượt mà cả hoạt ảnh pixel, biểu cảm tương tác lẫn các dòng chữ chạy dài như lời cảm ơn hoặc xin nhường đường. Điều khiển trực tiếp qua Bluetooth & Wi-Fi trên ứng dụng Lumintra, cấp nguồn 5V USB-C tiện lợi từ cổng sạc trên xe và dán chắc chắn mặt trong kính bằng silicon chịu nhiệt.",
                                "https://cdn.lumintra.shop/store/products/led/Led_64_32.webp",
                                List.of(
                                                "https://cdn.lumintra.shop/store/products/led/64x32-anh1.jpg",
                                                "https://cdn.lumintra.shop/store/products/led/64x32-anh2.jpg",
                                                "https://cdn.lumintra.shop/store/products/led/64x32-anh3.jpg",
                                                "https://cdn.lumintra.shop/store/products/led/64x32-anh4.jpg",
                                                "https://cdn.lumintra.shop/store/products/led/64x32-anh5.jpg",
                                                "https://cdn.lumintra.shop/store/products/led/64x32-anh6.jpg"),
                                ProductStatus.PUBLISHED,
                                Set.of(matrixTag),
                                buildLedSpec(
                                                "64x32",
                                                "192 × 96 × 18 mm",
                                                "P3 (3 mm)",
                                                "5V / 2A USB-C (cắm tẩu sạc ô tô)",
                                                "Bluetooth BLE + Wi-Fi (hỗ trợ OTA)",
                                                1000,
                                                "Kính hậu ô tô (Sedan, Hatchback, Crossover) — không khuất gương chiếu hậu",
                                                "Lớp dán silicon chịu nhiệt mặt trong kính, không hại phim cách nhiệt",
                                                "Tỷ lệ ngang 2:1 lý tưởng cho chữ chạy dài và hoạt ảnh pixel",
                                                "IP65 chống ẩm mặt LED, chịu nhiệt cabin -10°C đến 65°C",
                                                "Tấm LED 64×32, cáp nguồn USB-C dài 4m, bộ dán kính, hướng dẫn sử dụng"),
                                10L,
                                seededAny);

                seedLedProduct(
                                PRODUCT_LED_MINI,
                                new BigDecimal("145000.00"),
                                "Tấm LED ma trận siêu gọn 32×16 điểm ảnh chuyên gắn góc kính lái, kính tam giác cửa sau hoặc kính hông ô tô mà hoàn toàn không ảnh hưởng tầm quan sát khi lái xe. Thiết kế tối ưu cho các biểu tượng cảm xúc pixel, số điện thoại đỗ xe tạm thời và thông điệp ngắn dễ đọc cả ngày lẫn đêm. Kết nối Bluetooth nhanh qua ứng dụng Lumintra, tiêu thụ điện năng thấp với nguồn 5V USB-C cắm trực tiếp vào cổng USB hoặc tẩu sạc trên xe.",
                                "https://cdn.lumintra.shop/store/products/led/Led_32_16.webp",
                                List.of("https://cdn.lumintra.shop/store/products/led/Led_32_16.webp"),
                                ProductStatus.PUBLISHED,
                                Set.of(matrixTag),
                                buildLedSpec(
                                                "32x16",
                                                "96 × 48 × 16 mm",
                                                "P3 (3 mm)",
                                                "5V / 1.5A USB-C (cắm cổng USB / tẩu sạc ô tô)",
                                                "Bluetooth BLE (ứng dụng Lumintra)",
                                                900,
                                                "Góc kính lái, kính hông sau hoặc kính tam giác ô tô",
                                                "Lớp dán silicon mềm bám kính chịu nắng, dễ tháo lắp không để lại keo",
                                                "Chuyên dụng cho biểu tượng pixel, số điện thoại đỗ xe và chữ ngắn dễ đọc",
                                                "IP65 chống ẩm mặt LED, chịu nhiệt cabin -10°C đến 65°C",
                                                "Tấm LED 32×16, cáp nguồn USB-C dài 3.5m, bộ dán kính, hướng dẫn sử dụng"),
                                10L,
                                seededAny);

                Map<String, Long> seededCharacterVersions = seedCharacterProducts(tagsByName, seededAny);
                Long heoHongVersionId = seededCharacterVersions.get(PRODUCT_CHAR_01);
                Long capybaraVersionId = seededCharacterVersions.get(PRODUCT_CHAR_02);
                Long meoTimVersionId = seededCharacterVersions.get(PRODUCT_CHAR_03);
                Long demDaySaoTimVersionId = seededCharacterVersions.get(PRODUCT_CHAR_12);
                Long demDaySaoVersionId = seededCharacterVersions.get(PRODUCT_CHAR_13);

                seedStarterBundleProduct(
                                ledCompactModelId,
                                heoHongVersionId,
                                capybaraVersionId,
                                Set.of(matrixTag, cyberpunkTag, bundleTag),
                                seededAny);

                seedAnimeTrioBundleProduct(
                                meoTimVersionId,
                                demDaySaoTimVersionId,
                                demDaySaoVersionId,
                                Set.of(cyberpunkTag, cuteTag, bundleTag),
                                seededAny);

                retireLegacySubscriptionPlan(SUBSCRIPTION_PLAN_CODE_VIP, seededAny);

                seedSubscriptionProduct(
                                PRODUCT_SUB_STANDARD_30D,
                                SUBSCRIPTION_PLAN_CODE_STANDARD_30D,
                                new BigDecimal("399999.00"),
                                "Gói hội viên 30 ngày dành cho chủ xe muốn cá nhân hóa tấm LED kính xe linh hoạt hơn mỗi ngày. Mở rộng lên tối đa 5 mẫu chữ chạy (lời cảm ơn, xin nhường đường, số điện thoại đỗ xe) và 5 bản vẽ DIY tự thiết kế trên ứng dụng Lumintra, đồng thời tặng thêm +3 lượt chỉnh sửa miễn phí cho mỗi yêu cầu thiết kế nhân vật riêng.",
                                "https://cdn.lumintra.shop/store/products/subscription/Vip_Standard.webp",
                                false,
                                30,
                                3,
                                5,
                                5,
                                Map.of(),
                                "Tối đa 5 mẫu chữ & 5 bản DIY tự vẽ trên ứng dụng điện thoại · Cộng thêm +3 lượt chỉnh sửa miễn phí cho mỗi đơn thiết kế riêng",
                                Set.of(subscriptionTag),
                                seededAny);

                seedSubscriptionProduct(
                                PRODUCT_SUB_PRO_30D,
                                SUBSCRIPTION_PLAN_CODE_PRO_30D,
                                new BigDecimal("599999.00"),
                                "Gói hội viên 30 ngày tối ưu cho người chơi xe thích thay đổi phong cách trình chiếu trên kính hậu theo từng chuyến đi và dịp lễ. Nâng giới hạn lên 10 mẫu chữ chạy và 10 bản DIY tự vẽ lưu sẵn trên ứng dụng Lumintra để chuyển đổi nhanh qua Bluetooth, kèm ưu đãi +5 lượt chỉnh sửa miễn phí cho mỗi đơn thiết kế nhân vật riêng.",
                                "https://cdn.lumintra.shop/store/products/subscription/Vip_Extend.webp",
                                false,
                                30,
                                5,
                                10,
                                10,
                                Map.of(),
                                "Tối đa 10 mẫu chữ & 10 bản DIY tự vẽ trên ứng dụng điện thoại · Cộng thêm +5 lượt chỉnh sửa miễn phí cho mỗi đơn thiết kế riêng",
                                Set.of(subscriptionTag),
                                seededAny);

                seedSubscriptionProduct(
                                PRODUCT_SUB_ULTIMATE_LIFETIME,
                                SUBSCRIPTION_PLAN_CODE_ULTIMATE_LIFETIME,
                                new BigDecimal("1999999.00"),
                                "Gói hội viên trọn đời thanh toán một lần, mở khóa trọn vẹn trải nghiệm sáng tạo cho hệ sinh thái tấm LED gắn kính xe Lumintra. Lưu trữ tối đa 20 mẫu chữ chạy và 20 bản DIY tự vẽ trên ứng dụng Lumintra không giới hạn thời gian sử dụng, cùng đặc quyền +10 lượt chỉnh sửa miễn phí cho mọi đơn thiết kế nhân vật theo yêu cầu.",
                                "https://cdn.lumintra.shop/store/products/subscription/Vip_Pro.webp",
                                true,
                                null,
                                10,
                                20,
                                20,
                                Map.of(),
                                "Tối đa 20 mẫu chữ & 20 bản DIY tự vẽ trên ứng dụng điện thoại · Cộng thêm +10 lượt chỉnh sửa miễn phí cho mỗi đơn thiết kế riêng",
                                Set.of(subscriptionTag),
                                seededAny);

                if (seededAny.get()) {
                        storeCacheEvictor.evictAllProducts();
                }
                log.info("Store catalog seed data verification complete.");
        }

        private Map<String, TagEntity> seedTags(AtomicBoolean seededAny) {
                Map<String, TagEntity> tagsByName = new LinkedHashMap<>();
                for (TagSeedSpec spec : TAG_SEEDS) {
                        tagsByName.put(spec.name(), ensureTag(spec.name(), spec.description(), seededAny));
                }
                return tagsByName;
        }

        private Map<String, Long> seedCharacterProducts(Map<String, TagEntity> tagsByName, AtomicBoolean seededAny) {
                Long designerEmployeeId = resolveDesignerEmployeeId();
                Map<String, Long> versionIdsByProductName = new LinkedHashMap<>();
                for (CharacterSeedSpec spec : CHARACTER_SEEDS) {
                        Set<TagEntity> tags = resolveTags(spec.tagNames(), tagsByName);
                        long versionId = seedCharacterProduct(
                                        spec.productName(),
                                        spec.basePrice(),
                                        spec.description(),
                                        spec.previewUrl(),
                                        spec.ledBinaryUrl(),
                                        spec.frameCount(),
                                        spec.frameDelayMs(),
                                        spec.byteSize(),
                                        spec.status(),
                                        tags,
                                        designerEmployeeId,
                                        seededAny);
                        versionIdsByProductName.put(spec.productName(), versionId);
                }
                return versionIdsByProductName;
        }

        private Long resolveDesignerEmployeeId() {
                if (employeeLookupService == null) {
                        return null;
                }
                List<EmployeeProfileSnapshot> designers = employeeLookupService.findActiveDesigners();
                if (designers == null || designers.isEmpty()) {
                        return null;
                }
                if (designerEmail != null && !designerEmail.isBlank()) {
                        String normalizedEmail = designerEmail.trim();
                        for (EmployeeProfileSnapshot profile : designers) {
                                if (profile.email() != null && profile.email().equalsIgnoreCase(normalizedEmail)) {
                                        return profile.employeeId();
                                }
                        }
                }
                return designers.get(0).employeeId();
        }

        private Set<TagEntity> resolveTags(List<String> tagNames, Map<String, TagEntity> tagsByName) {
                Set<TagEntity> resolved = new LinkedHashSet<>();
                for (String tagName : tagNames) {
                        TagEntity tag = tagsByName.get(tagName);
                        if (tag != null) {
                                resolved.add(tag);
                        }
                }
                return resolved;
        }

        private TagEntity ensureTag(String name, String description, AtomicBoolean seededAny) {
                return tagRepository.findByName(name).orElseGet(() -> {
                        TagEntity saved = tagRepository.save(TagEntity.create(name, description));
                        seededAny.set(true);
                        log.info("Seeded store tag [tagId={}] [name={}]", saved.getTagId(), name);
                        return saved;
                });
        }

        private long seedLedProduct(
                        String productName,
                        BigDecimal basePrice,
                        String description,
                        String thumbnailUrl,
                        List<String> galleryUrls,
                        ProductStatus status,
                        Set<TagEntity> tags,
                        Map<String, Object> spec,
                        long stockQuantity,
                        AtomicBoolean seededAny) {
                ProductEntity product = findOrCreateProduct(
                                productName,
                                ProductType.LED,
                                basePrice,
                                description,
                                thumbnailUrl,
                                galleryUrls,
                                status,
                                tags,
                                seededAny);

                if (galleryUrls != null && !galleryUrls.isEmpty()
                                && List.of(thumbnailUrl).equals(product.getGalleryUrls())
                                && !galleryUrls.equals(product.getGalleryUrls())) {
                        product.setGalleryUrls(galleryUrls);
                        productRepository.save(product);
                        seededAny.set(true);
                }

                return ledModelLookupService.findByProductId(product.getProductId())
                                .map(snapshot -> snapshot.modelId())
                                .orElseGet(() -> {
                                        // Only for a product just created, so a link a manager removed never comes back.
                                        product.setReviewVideoUrl(TEMPORARY_LED_REVIEW_VIDEO_URL);
                                        long modelId = ledModelCreationService.createForProduct(
                                                        product.getProductId(), productName, spec, stockQuantity);
                                        seededAny.set(true);
                                        log.info("Seeded LED hardware model [modelId={}] [productId={}] [stockQuantity={}]",
                                                        modelId, product.getProductId(), stockQuantity);
                                        return modelId;
                                });
        }

        private long seedCharacterProduct(
                        String productName,
                        BigDecimal basePrice,
                        String description,
                        String previewUrl,
                        String ledBinaryUrl,
                        int frameCount,
                        int frameDelayMs,
                        int byteSize,
                        ProductStatus status,
                        Set<TagEntity> tags,
                        Long designerEmployeeId,
                        AtomicBoolean seededAny) {
                ProductEntity product = findOrCreateProduct(
                                productName,
                                ProductType.CHARACTER,
                                basePrice,
                                description,
                                previewUrl,
                                List.of(),
                                status,
                                tags,
                                seededAny);

                if (product.getGalleryUrls() != null && !product.getGalleryUrls().isEmpty()) {
                        product.setGalleryUrls(List.of());
                        productRepository.save(product);
                        seededAny.set(true);
                }

                return characterLookupService.findVersionIdByProductId(product.getProductId())
                                .map(existingVersionId -> {
                                        if (designerEmployeeId != null
                                                        && characterCreationService.assignCreatorIfUnownedForProduct(
                                                                        product.getProductId(), designerEmployeeId)) {
                                                seededAny.set(true);
                                        }
                                        return existingVersionId;
                                })
                                .orElseGet(() -> {
                                        long versionId = characterCreationService.createForProduct(
                                                        product.getProductId(),
                                                        designerEmployeeId,
                                                        productName,
                                                        description,
                                                        1,
                                                        previewUrl,
                                                        ledBinaryUrl,
                                                        frameCount,
                                                        frameDelayMs,
                                                        byteSize);
                                        seededAny.set(true);
                                        log.info("Seeded character version [productId={}] [versionId={}] [creatorEmployeeId={}] [name={}]",
                                                        product.getProductId(), versionId, designerEmployeeId, productName);
                                        return versionId;
                                });
        }

        private void seedStarterBundleProduct(
                        Long ledCompactModelId,
                        Long heoHongVersionId,
                        Long capybaraVersionId,
                        Set<TagEntity> tags,
                        AtomicBoolean seededAny) {
                ProductEntity product = findOrCreateProduct(
                                PRODUCT_BUNDLE_STARTER,
                                ProductType.BUNDLE,
                                new BigDecimal("209000.00"),
                                "Gói trọn bộ khởi đầu cho xe hơi gồm 1 tấm LED Lumintra 64×32 Gọn Nhẹ gắn kính hậu ô tô cùng 2 nhân vật pixel nổi bật Heo Hồng Cổ Điển và Capybara Ôm Táo Đỏ. Mua trọn gói tiết kiệm ngay 36.000đ so với mua lẻ, đầy đủ phụ kiện cáp nguồn 5V USB-C và lớp dán kính để lắp đặt và trình chiếu ngay sau khi nhận hàng. Hệ thống tự động trừ phần giá nhân vật nếu tài khoản bạn đã sở hữu sẵn.",
                                "https://cdn.lumintra.shop/store/products/bundle/Combo1.png",
                                List.of("https://cdn.lumintra.shop/store/products/bundle/Combo1.png"),
                                ProductStatus.PUBLISHED,
                                tags,
                                seededAny);

                if (bundleRepository.findByProductId(product.getProductId()).isEmpty()) {
                        BundleEntity bundle = bundleRepository.save(BundleEntity.create(
                                        product.getProductId(),
                                        PRODUCT_BUNDLE_STARTER,
                                        "Gói trọn bộ 1 tấm LED kính xe 64×32 Gọn Nhẹ kèm cặp nhân vật Heo Hồng Cổ Điển và Capybara Ôm Táo Đỏ",
                                        new BigDecimal("245000.00"),
                                        new BigDecimal("209000.00"),
                                        ProductStatus.PUBLISHED.name(),
                                        Instant.now().minus(7, ChronoUnit.DAYS),
                                        null));
                        bundleItemRepository.save(BundleItemEntity.createLedItem(bundle, ledCompactModelId, 1));
                        bundleItemRepository.save(BundleItemEntity.createCharacterItem(bundle, heoHongVersionId, 1));
                        bundleItemRepository.save(BundleItemEntity.createCharacterItem(bundle, capybaraVersionId, 1));
                        seededAny.set(true);
                        log.info("Seeded bundle product [productId={}] [bundleId={}]",
                                        product.getProductId(), bundle.getBundleId());
                }
        }

        private void seedAnimeTrioBundleProduct(
                        Long meoTimVersionId,
                        Long demDaySaoTimVersionId,
                        Long demDaySaoVersionId,
                        Set<TagEntity> tags,
                        AtomicBoolean seededAny) {
                ProductEntity product = findOrCreateProduct(
                                PRODUCT_BUNDLE_ANIME_TRIO,
                                ProductType.BUNDLE,
                                new BigDecimal("109000.00"),
                                "Bộ sưu tập 3 tác phẩm pixel tông đêm huyền ảo gồm Mèo Tím Huyền Bí, Đêm Đầy Sao Tím và Đêm Đầy Sao — được tinh chỉnh độ tương phản cao giúp kính sau ô tô nổi bật đầy cuốn hút khi di chuyển buổi tối. Mua trọn gói tiết kiệm ngay 24.000đ so với mua lẻ từng nhân vật, kích hoạt tức thì vào Thư viện tài khoản để chiếu lên mọi tấm LED kính xe Lumintra qua ứng dụng điện thoại.",
                                "https://cdn.lumintra.shop/store/products/bundle/Bundle2.webp",
                                List.of("https://cdn.lumintra.shop/store/products/bundle/Bundle2.webp"),
                                ProductStatus.PUBLISHED,
                                tags,
                                seededAny);

                if (bundleRepository.findByProductId(product.getProductId()).isEmpty()) {
                        BundleEntity bundle = bundleRepository.save(BundleEntity.create(
                                        product.getProductId(),
                                        PRODUCT_BUNDLE_ANIME_TRIO,
                                        "Bộ sưu tập 3 nhân vật pixel tông đêm chiếu kính xe: Mèo Tím Huyền Bí, Đêm Đầy Sao Tím và Đêm Đầy Sao",
                                        new BigDecimal("133000.00"),
                                        new BigDecimal("109000.00"),
                                        ProductStatus.PUBLISHED.name(),
                                        Instant.now().minus(5, ChronoUnit.DAYS),
                                        null));
                        bundleItemRepository.save(BundleItemEntity.createCharacterItem(bundle, meoTimVersionId, 1));
                        bundleItemRepository.save(BundleItemEntity.createCharacterItem(bundle, demDaySaoTimVersionId, 1));
                        bundleItemRepository.save(BundleItemEntity.createCharacterItem(bundle, demDaySaoVersionId, 1));
                        seededAny.set(true);
                        log.info("Seeded bundle product [productId={}] [bundleId={}]",
                                        product.getProductId(), bundle.getBundleId());
                }
        }

        private void retireLegacySubscriptionPlan(String planCode, AtomicBoolean seededAny) {
                subscriptionDetailRepository.findByPlanCode(planCode).ifPresent(legacyDetail -> {
                        if (legacyDetail.isAllAccessCharacters()) {
                                legacyDetail.setAllAccessCharacters(false);
                                subscriptionDetailRepository.save(legacyDetail);
                                seededAny.set(true);
                        }
                        if (legacyDetail.getProductId() != null) {
                                productRepository.findById(legacyDetail.getProductId()).ifPresent(existingProduct -> {
                                        if (existingProduct.getStatus() == ProductStatus.PUBLISHED) {
                                                existingProduct.setStatus(ProductStatus.UNPUBLISHED);
                                                productRepository.save(existingProduct);
                                                seededAny.set(true);
                                                log.info("Unpublished retired subscription plan [productId={}] [planCode={}]",
                                                                existingProduct.getProductId(), planCode);
                                        }
                                });
                        }
                });
        }

        private void seedSubscriptionProduct(
                        String productName,
                        String planCode,
                        BigDecimal price,
                        String description,
                        String thumbnailUrl,
                        boolean isLifetime,
                        Integer durationDays,
                        int freeCommissionRevisions,
                        int maxMobileSlots,
                        int maxDiySlots,
                        Map<String, Object> benefitFeatures,
                        String benefitSummary,
                        Set<TagEntity> tags,
                        AtomicBoolean seededAny) {
                ProductEntity existingByName = productRepository.findFirstByProductName(productName).orElse(null);
                if (existingByName == null) {
                        var legacyDetailOpt = subscriptionDetailRepository.findByPlanCode(planCode);
                        if (legacyDetailOpt.isPresent()) {
                                SubscriptionDetailEntity legacyDetail = legacyDetailOpt.get();
                                boolean detailChanged = false;
                                if (!productName.equals(legacyDetail.getPlanName())) {
                                        legacyDetail.setPlanName(productName);
                                        detailChanged = true;
                                }
                                if (legacyDetail.isAllAccessCharacters()) {
                                        legacyDetail.setAllAccessCharacters(false);
                                        detailChanged = true;
                                }
                                if (legacyDetail.getMaxDiyDesigns() != maxDiySlots) {
                                        legacyDetail.setMaxDiyDesigns(maxDiySlots);
                                        detailChanged = true;
                                }
                                if (!benefitSummary.equals(legacyDetail.getPerksDescription())) {
                                        legacyDetail.setPerksDescription(benefitSummary);
                                        detailChanged = true;
                                }
                                if (detailChanged) {
                                        subscriptionDetailRepository.save(legacyDetail);
                                        seededAny.set(true);
                                }
                                if (legacyDetail.getProductId() != null) {
                                        productRepository.findById(legacyDetail.getProductId()).ifPresent(existingProduct -> {
                                                existingProduct.setProductName(productName);
                                                existingProduct.setDescription(description);
                                                existingProduct.setThumbnailUrl(thumbnailUrl);
                                                existingProduct.setGalleryUrls(List.of());
                                                productRepository.save(existingProduct);
                                                seededAny.set(true);
                                        });
                                }
                                return;
                        }
                }

                ProductEntity product = existingByName != null
                                ? existingByName
                                : findOrCreateProduct(
                                                productName,
                                                ProductType.SUBSCRIPTION,
                                                price,
                                                description,
                                                thumbnailUrl,
                                                List.of(),
                                                ProductStatus.PUBLISHED,
                                                tags,
                                                seededAny);

                if (existingByName != null) {
                        List<String> expectedGallery = List.of();
                        boolean mediaChanged = !thumbnailUrl.equals(existingByName.getThumbnailUrl())
                                        || !expectedGallery.equals(existingByName.getGalleryUrls());
                        if (mediaChanged) {
                                existingByName.setThumbnailUrl(thumbnailUrl);
                                existingByName.setGalleryUrls(expectedGallery);
                                productRepository.save(existingByName);
                                seededAny.set(true);
                        }
                }

                var existingDetailOpt = subscriptionDetailRepository.findByProductId(product.getProductId());
                if (existingDetailOpt.isPresent()) {
                        SubscriptionDetailEntity existingDetail = existingDetailOpt.get();
                        boolean wasAllAccess = existingDetail.isAllAccessCharacters();
                        boolean detailChanged = false;
                        if (wasAllAccess) {
                                existingDetail.setAllAccessCharacters(false);
                                detailChanged = true;
                        }
                        if (existingDetail.getMaxDiyDesigns() != maxDiySlots) {
                                existingDetail.setMaxDiyDesigns(maxDiySlots);
                                detailChanged = true;
                        }
                        if (detailChanged) {
                                existingDetail.setPerksDescription(benefitSummary);
                                subscriptionDetailRepository.save(existingDetail);
                                boolean productChanged = false;
                                if (!description.equals(product.getDescription())) {
                                        product.setDescription(description);
                                        productChanged = true;
                                }
                                if (wasAllAccess && (product.getBasePrice() == null
                                                || product.getBasePrice().compareTo(price) != 0)) {
                                        product.setBasePrice(price);
                                        productChanged = true;
                                }
                                if (productChanged) {
                                        productRepository.save(product);
                                }
                                seededAny.set(true);
                        }
                        return;
                }

                if (subscriptionDetailRepository.findByPlanCode(planCode).isEmpty()) {
                        subscriptionDetailRepository.save(SubscriptionDetailEntity.create(
                                        product.getProductId(),
                                        planCode,
                                        productName,
                                        isLifetime,
                                        durationDays,
                                        false,
                                        freeCommissionRevisions,
                                        maxMobileSlots,
                                        maxDiySlots,
                                        benefitFeatures,
                                        benefitSummary));
                        seededAny.set(true);
                        log.info("Seeded subscription detail [productId={}] [planCode={}]",
                                        product.getProductId(), planCode);
                }
        }

        private ProductEntity findOrCreateProduct(
                        String productName,
                        ProductType productType,
                        BigDecimal basePrice,
                        String description,
                        String thumbnailUrl,
                        List<String> galleryUrls,
                        ProductStatus status,
                        Set<TagEntity> tags,
                        AtomicBoolean seededAny) {
                return productRepository.findFirstByProductName(productName).orElseGet(() -> {
                        ProductEntity saved = productRepository.save(ProductEntity.create(
                                        productName,
                                        productType,
                                        basePrice,
                                        description,
                                        thumbnailUrl,
                                        galleryUrls,
                                        status,
                                        tags));
                        seededAny.set(true);
                        log.info("Seeded store product [productId={}] [productName={}] [type={}] [status={}]",
                                        saved.getProductId(), productName, productType, status);
                        return saved;
                });
        }

        private Map<String, Object> buildLedSpec(
                        String resolution,
                        String dimensionsMm,
                        String pixelPitch,
                        String voltage,
                        String connectivity,
                        int brightnessNits,
                        String mountingPosition,
                        String mountingMethod,
                        String displayPerformance,
                        String environmentResistance,
                        String packageContents) {
                Map<String, Object> spec = new LinkedHashMap<>();
                spec.put("resolution", resolution);
                spec.put("dimensionsMm", dimensionsMm);
                spec.put("pixelPitch", pixelPitch);
                spec.put("voltage", voltage);
                spec.put("connectivity", connectivity);
                spec.put("brightnessNits", brightnessNits);
                spec.put("attributes", List.of(
                                Map.of("label", "Độ phân giải", "value", resolution + " điểm ảnh RGB"),
                                Map.of("label", "Kích thước (mm)", "value", dimensionsMm),
                                Map.of("label", "Khoảng cách điểm ảnh", "value", pixelPitch),
                                Map.of("label", "Độ sáng (nits)", "value", brightnessNits + " nits"),
                                Map.of("label", "Nguồn điện", "value", voltage),
                                Map.of("label", "Kết nối", "value", connectivity),
                                Map.of("label", "Vị trí lắp đặt", "value", mountingPosition),
                                Map.of("label", "Cơ chế gắn kính", "value", mountingMethod),
                                Map.of("label", "Khả năng hiển thị", "value", displayPerformance),
                                Map.of("label", "Kháng ẩm & nhiệt độ", "value", environmentResistance),
                                Map.of("label", "Bộ sản phẩm gồm", "value", packageContents),
                                Map.of("label", "Bảo hành", "value", "180 ngày chính hãng Lumintra")
                ));
                return spec;
        }

        public record TagSeedSpec(String name, String description) {
        }

        public record CharacterSeedSpec(
                        String productName,
                        BigDecimal basePrice,
                        String description,
                        String previewUrl,
                        String ledBinaryUrl,
                        int frameCount,
                        int frameDelayMs,
                        int byteSize,
                        ProductStatus status,
                        List<String> tagNames) {
        }
}
