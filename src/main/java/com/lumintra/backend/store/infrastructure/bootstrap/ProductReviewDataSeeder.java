package com.lumintra.backend.store.infrastructure.bootstrap;

import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductEntity;
import com.lumintra.backend.store.infrastructure.persistence.entity.ProductReviewEntity;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductRepository;
import com.lumintra.backend.store.infrastructure.persistence.repository.ProductReviewRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeds realistic Vietnamese product reviews across the seeded store catalog (LED panels,
 * characters, bundles, and subscriptions) after IAM, Store, and Commerce seeders run.
 * Uses the secondary realistic customer accounts so the primary test customer can still
 * test creating new reviews on purchased products.
 */
@Component
@Order(8)
@RequiredArgsConstructor
public class ProductReviewDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ProductReviewDataSeeder.class);

    private static final String SEED_CUSTOMER_2_EMAIL = "minhanh.nguyen@gmail.com";
    private static final String SEED_CUSTOMER_3_EMAIL = "quocbao.tran@gmail.com";
    private static final String SEED_CUSTOMER_4_EMAIL = "thaovy.le@gmail.com";

    private final ProductRepository productRepository;
    private final ProductReviewRepository productReviewRepository;
    private final CustomerLookupService customerLookupService;

    @Value("${app.seed.test-customer-email:}")
    private String primaryCustomerEmail;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        log.info("Checking database for base Product Review seed data...");

        if (productReviewRepository.count() > 0) {
            log.info("Product reviews already seeded. Skipping.");
            return;
        }

        List<Long> reviewerIds = resolveReviewerIds();
        if (reviewerIds.isEmpty()) {
            log.warn("No customer accounts found in database. Skipping Product Review seed data.");
            return;
        }

        Instant now = Instant.now();
        int seededCount = 0;

        for (Map.Entry<String, List<ReviewSeedSpec>> entry : buildReviewSeedsByProductName().entrySet()) {
            ProductEntity product = productRepository.findFirstByProductName(entry.getKey()).orElse(null);
            if (product == null || product.getProductId() == null) {
                continue;
            }
            List<ReviewSeedSpec> specs = entry.getValue();
            int limit = Math.min(specs.size(), reviewerIds.size());
            for (int i = 0; i < limit; i++) {
                ReviewSeedSpec spec = specs.get(i);
                Long reviewerId = reviewerIds.get(i);
                ProductReviewEntity saved = productReviewRepository.saveAndFlush(
                        ProductReviewEntity.create(product.getProductId(), reviewerId, spec.rating(), spec.comment())
                );
                Instant createdAt = now.minus(spec.daysAgo(), ChronoUnit.DAYS)
                        .minus(spec.hoursOffset(), ChronoUnit.HOURS);
                productReviewRepository.updateTimestampsForSeed(saved.getReviewId(), createdAt);
                seededCount++;
            }
        }

        log.info("Seeded {} product reviews across seeded store catalog [reviewers={}].",
                seededCount, reviewerIds.size());
    }

    private List<Long> resolveReviewerIds() {
        List<Long> ids = new ArrayList<>();
        addCustomerIfPresent(ids, SEED_CUSTOMER_2_EMAIL);
        addCustomerIfPresent(ids, SEED_CUSTOMER_3_EMAIL);
        addCustomerIfPresent(ids, SEED_CUSTOMER_4_EMAIL);

        if (ids.isEmpty()) {
            if (primaryCustomerEmail != null && !primaryCustomerEmail.isBlank()) {
                addCustomerIfPresent(ids, primaryCustomerEmail.trim());
            }
            if (ids.isEmpty()) {
                customerLookupService.findFirstProfile()
                        .map(CustomerProfileSnapshot::customerId)
                        .ifPresent(ids::add);
            }
        }
        return ids;
    }

    private void addCustomerIfPresent(List<Long> target, String email) {
        customerLookupService.findProfileByEmail(email)
                .map(CustomerProfileSnapshot::customerId)
                .filter(id -> id != null && !target.contains(id))
                .ifPresent(target::add);
    }

    private static Map<String, List<ReviewSeedSpec>> buildReviewSeedsByProductName() {
        Map<String, List<ReviewSeedSpec>> map = new LinkedHashMap<>();

        // ==================== 3 LED HARDWARE MODELS ====================
        map.put(StoreDataSeeder.PRODUCT_LED_PRO, List.of(
                new ReviewSeedSpec(5, 2, 3,
                        "Gắn lên kính hậu xe SUV nhìn cực kỳ nét, ban ngày trời nắng có phim cách nhiệt vẫn thấy rõ từng điểm ảnh. Đêm chỉnh giảm độ sáng trên app Lumintra rất dịu mắt, không làm chói xe đi sau."),
                new ReviewSeedSpec(5, 9, 6,
                        "Bản 64×64 hiển thị ảnh động GIF mượt và chi tiết hơn hẳn, cáp USB-C dài 4m đi dây gọn từ tẩu sạc ra kính sau không cần nối thêm. Miếng dán silicon bám chắc mà tháo ra không dính keo."),
                new ReviewSeedSpec(4, 18, 2,
                        "Độ sáng và màu sắc rất tốt, kết nối Bluetooth với app nhanh. Trừ nhẹ 1 sao vì lúc dán lên kính cong cần vuốt kỹ mép cho khít, còn lại dùng ổn định.")
        ));

        map.put(StoreDataSeeder.PRODUCT_LED_COMPACT, List.of(
                new ReviewSeedSpec(5, 1, 5,
                        "Khổ ngang 64×32 gắn kính hậu sedan vừa đẹp, không hề khuất tầm nhìn gương chiếu hậu. Chạy chữ cảm ơn với xin nhường đường đọc rất dễ chịu, ai đi sau cũng thích."),
                new ReviewSeedSpec(5, 11, 4,
                        "Dáng gọn nhẹ, cắm trực tiếp cổng USB-C trên xe là chạy ngay. Tỷ lệ 2:1 hợp cả chữ chạy lẫn các nhân vật pixel ngang, đóng gói kỹ và giao hàng nhanh."),
                new ReviewSeedSpec(4, 24, 7,
                        "Hiển thị sáng rõ, dễ cài đặt qua điện thoại. Nếu chạy hình vuông 64×64 thì sẽ tự căn khung gọn lại, nhưng dùng cho chữ chạy và ảnh ngang thì quá hợp lý.")
        ));

        map.put(StoreDataSeeder.PRODUCT_LED_MINI, List.of(
                new ReviewSeedSpec(5, 4, 2,
                        "Kích thước 32×16 nhỏ gọn, gắn góc dưới kính lái để hiện số điện thoại đỗ xe rất tiện và lịch sự, không cản tầm nhìn chút nào."),
                new ReviewSeedSpec(4, 15, 8,
                        "Gắn kính hông sau nhìn khá xinh, hợp mấy biểu tượng trái tim hoặc chữ ngắn. Nguồn 5V cắm tẩu sạc tiết kiệm điện, dùng đi phố buổi tối rất nổi."),
                new ReviewSeedSpec(4, 29, 3,
                        "Nhỏ nhưng đèn sáng đều, dán lên kính rất chắc. Phù hợp nhu cầu cơ bản cần hiện icon và dòng chữ ngắn gọn.")
        ));

        // ==================== 13 CHARACTER PRODUCTS ====================
        map.put(StoreDataSeeder.PRODUCT_CHAR_01, List.of(
                new ReviewSeedSpec(5, 3, 2,
                        "Bé heo hồng lên tấm LED kính hậu siêu dễ thương, màu hồng sáng rõ nên đi trời tối nhìn từ xa vẫn nhận ra ngay."),
                new ReviewSeedSpec(5, 14, 5,
                        "Giá mềm mà nét vẽ pixel sạch sẽ, đẩy qua app Lumintra lên bảng 64×32 chưa tới 5 giây là hiển thị ngay."),
                new ReviewSeedSpec(4, 27, 1,
                        "Đáng yêu, bé nhà mình cực thích mỗi khi ra xe. Màu nền xanh cỏ hiển thị khá tươi trên LED.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_02, List.of(
                new ReviewSeedSpec(5, 2, 8,
                        "Capybara ôm táo đỏ lên kính xe nhìn chill lắm, độ tương phản cao nên xuyên qua phim cách nhiệt vẫn nét căng."),
                new ReviewSeedSpec(5, 12, 3,
                        "Xe dừng đèn đỏ mấy anh đi sau cứ cười suốt vì hình Capybara quá hài. Đáng tiền!"),
                new ReviewSeedSpec(5, 22, 6,
                        "Màu đỏ của quả táo nổi bật trên nền tối, chiếu lên tấm LED 64×64 rất sắc nét.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_03, List.of(
                new ReviewSeedSpec(5, 5, 4,
                        "Nền tối hoàn toàn nên chạy xe ban đêm cực kỳ đẹp, không bị lóa khung kính mà đôi mắt mèo sáng sắc sảo."),
                new ReviewSeedSpec(4, 16, 2,
                        "Phong cách huyền bí rất hợp xe màu đen. Chiếu buổi tối ăn đứt nhiều mẫu khác."),
                new ReviewSeedSpec(5, 31, 5,
                        "Tông tím neon nhìn sang và cá tính, đồng bộ lên LED rất nhanh.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_04, List.of(
                new ReviewSeedSpec(5, 3, 7,
                        "Hoạt ảnh 12 khung hình chuyển động mượt mà không hề bị khựng, màu neon lên kính sau cực kỳ thu hút."),
                new ReviewSeedSpec(5, 13, 1,
                        "Bản GIF chạy vòng lặp tự nhiên, truyền qua Bluetooth sang tấm LED 64×64 rất ổn định."),
                new ReviewSeedSpec(4, 26, 4,
                        "Hiệu ứng bắt mắt, đi tối nhìn rất nổi bật. Mình thường bật khi đi chơi cuối tuần.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_05, List.of(
                new ReviewSeedSpec(5, 6, 3,
                        "Màu sắc tươi sáng đúng tinh thần hoạt hình phiêu lưu, hiển thị trên kính xe ban ngày vẫn rất rõ nét."),
                new ReviewSeedSpec(4, 19, 6,
                        "Chi tiết pixel vẽ tỉ mỉ, lên tấm 64×64 rất đẹp. Tấm nhỏ hơn thì sẽ hơi dày chi tiết một chút.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_06, List.of(
                new ReviewSeedSpec(5, 4, 9,
                        "Đi cao tốc buổi tối bật cảnh ánh trăng sau núi nhìn cực kỳ thư giãn và tinh tế, ánh sáng dịu không gây chói."),
                new ReviewSeedSpec(5, 17, 2,
                        "Thiết kế tối giản nhưng có chiều sâu, hợp người thích phong cách nhẹ nhàng, sang trọng trên xe."),
                new ReviewSeedSpec(4, 33, 5,
                        "Lên kính hậu rất êm mắt, hợp cả bản 64×64 lẫn 64×32.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_07, List.of(
                new ReviewSeedSpec(5, 2, 4,
                        "GIF chuyển động chậm rãi đầy chất Nhật Bản, màu áo kimono đỏ nổi bật hẳn trên nền núi Phú Sĩ."),
                new ReviewSeedSpec(5, 15, 3,
                        "Một trong những hoạt ảnh đẹp nhất trên store, lên tấm LED 64×64 nhìn nghệ lắm."),
                new ReviewSeedSpec(4, 28, 7,
                        "Khung hình mượt, tông màu hài hòa. Chạy tối ở độ sáng mức 6 là đẹp nhất.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_08, List.of(
                new ReviewSeedSpec(5, 7, 2,
                        "Ánh cam bí ngô với đàn dơi bay lên kính sau buổi tối cực kỳ ấn tượng, đúng không khí lễ hội."),
                new ReviewSeedSpec(4, 20, 5,
                        "Độ tương phản tốt, chuyển động rõ ràng. Mua sẵn để dịp lễ bật lên trang trí xe quá hợp."),
                new ReviewSeedSpec(5, 35, 3,
                        "Lâu đài pixel vẽ chi tiết, nhìn từ xa vẫn nhận ra ngay hiệu ứng dơi bay.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_09, List.of(
                new ReviewSeedSpec(5, 8, 6,
                        "Fan game pixel nhìn là mê ngay, màu xanh tán cây và bầu trời lên LED rất đúng chất cổ điển."),
                new ReviewSeedSpec(4, 21, 1,
                        "Nét vẽ rõ ràng, hiển thị tốt trên tấm 64×64. Gợi nhớ tuổi thơ cày game.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_10, List.of(
                new ReviewSeedSpec(5, 1, 8,
                        "Tông hồng hoa anh đào rạng rỡ siêu cưng, chuyển động 2 khung hình nhẹ nhàng mà rất nổi bật trên kính hậu."),
                new ReviewSeedSpec(5, 10, 4,
                        "Lên màu hồng và xanh trời cực chuẩn, các bạn nữ đi xe chắc chắn thích mẫu này."),
                new ReviewSeedSpec(5, 25, 2,
                        "Mua tặng vợ gắn lên kính sau xe hatchback, nhìn ngoài trời sáng đẹp hơn mong đợi.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_11, List.of(
                new ReviewSeedSpec(5, 5, 1,
                        "Biểu tượng trái tim đỏ cực rõ, mình hay bật thay lời cảm ơn khi được xe sau nhường đường."),
                new ReviewSeedSpec(5, 18, 6,
                        "Đơn giản mà hiệu quả, chiếu trên tấm LED mini 32×16 góc kính vẫn đọc nét căng."),
                new ReviewSeedSpec(4, 30, 3,
                        "Giá hợp lý, màu đỏ rực dễ nhìn cả ban ngày lẫn trời mưa.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_12, List.of(
                new ReviewSeedSpec(5, 3, 5,
                        "Nền đêm tím neon lấp lánh siêu hút mắt khi đi buổi tối, hợp với xe dán phim tối màu."),
                new ReviewSeedSpec(5, 16, 8,
                        "Độ tương phản cao, các ngôi sao sáng rõ mà không bị nhòe điểm ảnh trên tấm LED."),
                new ReviewSeedSpec(4, 32, 2,
                        "Màu tím điện lên đèn rất đẹp, mình hay đổi qua lại với mẫu Đêm Đầy Sao xanh.")
        ));

        map.put(StoreDataSeeder.PRODUCT_CHAR_13, List.of(
                new ReviewSeedSpec(5, 6, 4,
                        "Bầu trời sao xanh thẫm nhìn rất sâu và dịu mắt, đi đường dài ban đêm bật suốt không thấy rối."),
                new ReviewSeedSpec(5, 23, 3,
                        "Trang nhã, không quá chói lóa nhưng vẫn tạo điểm nhấn riêng cho kính hậu ô tô.")
        ));

        // ==================== 2 BUNDLES ====================
        map.put(StoreDataSeeder.PRODUCT_BUNDLE_STARTER, List.of(
                new ReviewSeedSpec(5, 2, 6,
                        "Mua trọn bộ lần đầu quá hời, vừa có tấm LED 64×32 gắn kính hậu vừa có sẵn Heo Hồng với Capybara để chiếu ngay khỏi mất công chọn lẻ."),
                new ReviewSeedSpec(5, 13, 3,
                        "Rất thích tính năng tự trừ tiền nhân vật đã sở hữu sẵn. Hàng đóng gói cẩn thận, đủ cáp 4m và miếng dán kính."),
                new ReviewSeedSpec(4, 27, 5,
                        "Tiết kiệm hơn mua rời kha khá, lắp lên kính xe 5 phút là xong và kết nối app mượt.")
        ));

        map.put(StoreDataSeeder.PRODUCT_BUNDLE_ANIME_TRIO, List.of(
                new ReviewSeedSpec(5, 4, 3,
                        "Cả 3 nhân vật đều là tông đêm nên chiếu lên kính sau buổi tối đồng bộ và cực kỳ đẹp, tiết kiệm hơn mua lẻ."),
                new ReviewSeedSpec(5, 17, 7,
                        "Thanh toán xong vào Thư viện có ngay đủ 3 mẫu để thay đổi theo tâm trạng mỗi ngày."),
                new ReviewSeedSpec(4, 34, 2,
                        "Bộ ba rất hợp xe màu tối, đặc biệt mẫu Mèo Tím với Đêm Đầy Sao Tím lên LED sáng sắc nét.")
        ));

        // ==================== 3 SUBSCRIPTION PLANS ====================
        map.put(StoreDataSeeder.PRODUCT_SUB_STANDARD_30D, List.of(
                new ReviewSeedSpec(5, 3, 4,
                        "Lưu sẵn 5 mẫu chữ chạy trên app cực tiện: lời cảm ơn, xin nhường đường, số điện thoại đỗ xe, bấm một chạm là đổi lên kính xe ngay."),
                new ReviewSeedSpec(4, 14, 2,
                        "Có thêm 5 slot tự vẽ DIY và +3 lượt sửa miễn phí khi đặt vẽ riêng, rất đáng nâng cấp nếu hay thay đổi nội dung LED."),
                new ReviewSeedSpec(5, 28, 6,
                        "Kích hoạt gói tức thì sau khi thanh toán, giao diện quản lý trên điện thoại mượt mà.")
        ));

        map.put(StoreDataSeeder.PRODUCT_SUB_PRO_30D, List.of(
                new ReviewSeedSpec(5, 5, 2,
                        "10 mẫu chữ và 10 bản DIY tha hồ sáng tạo cho từng chuyến roadtrip và dịp lễ. Cộng thêm 5 lượt chỉnh sửa commission nên đặt vẽ nhân vật riêng rất yên tâm."),
                new ReviewSeedSpec(5, 19, 5,
                        "Phù hợp cho anh em mê vọc vạch pixel trên app, lưu nhiều mẫu sẵn chuyển qua Bluetooth siêu nhanh."),
                new ReviewSeedSpec(4, 36, 4,
                        "Quyền lợi rộng rãi, dùng một tháng thấy rất đáng tiền cho ai thường xuyên cập nhật màn hình LED kính xe.")
        ));

        map.put(StoreDataSeeder.PRODUCT_SUB_ULTIMATE_LIFETIME, List.of(
                new ReviewSeedSpec(5, 7, 3,
                        "Mua một lần dùng trọn đời khỏi lo gia hạn. 20 mẫu chữ + 20 bản DIY lưu thoải mái cho cả gia đình, lại có tận +10 lượt chỉnh sửa cho mỗi đơn thiết kế riêng."),
                new ReviewSeedSpec(5, 21, 6,
                        "Đầu tư lâu dài quá hợp lý vì mình gắn 2 tấm LED trên xe và hay đặt commission mới. Quyền lợi mở khóa đầy đủ ngay lập tức.")
        ));

        return map;
    }

    private record ReviewSeedSpec(int rating, long daysAgo, long hoursOffset, String comment) {}
}
