package com.lumintra.backend.commission.infrastructure.bootstrap;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumintra.backend.commission.application.ApproveCommissionRequestUseCase;
import com.lumintra.backend.commission.application.PostDeliverableCardUseCase;
import com.lumintra.backend.commission.domain.model.CommissionDeadlinePolicy;
import com.lumintra.backend.commission.domain.model.CommissionMessageSenderRole;
import com.lumintra.backend.commission.domain.service.CommissionDeadlineMessages;
import com.lumintra.backend.commission.domain.service.CommissionPaymentMessages;
import com.lumintra.backend.commission.domain.model.CommissionMessageType;
import com.lumintra.backend.commission.domain.model.CommissionPriceBreakdownSnapshot;
import com.lumintra.backend.commission.domain.model.CommissionPriceBreakdownSnapshot.OptionSnapshot;
import com.lumintra.backend.commission.domain.model.CommissionPriceBreakdownSnapshot.RuleSelectionSnapshot;
import com.lumintra.backend.commission.domain.model.CommissionStatus;
import com.lumintra.backend.commission.domain.model.CommissionSubmissionStatus;
import com.lumintra.backend.commission.domain.model.ModifierType;
import com.lumintra.backend.commission.domain.model.SelectionType;
import com.lumintra.backend.commission.domain.model.SystemPricingRules;
import com.lumintra.backend.commission.domain.model.UiType;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator.ModifierCalculationResult;
import com.lumintra.backend.commission.domain.service.PricingInvariantValidator.ModifierLineInput;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionAttachmentEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionDrawingDeadlineEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionMessageEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceConfigEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPriceOptionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionPricingTierEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionSubmissionEntity;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionAttachmentRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionDrawingDeadlineRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionMessageRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPriceConfigRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionPricingTierRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionRequestRepository;
import com.lumintra.backend.commission.infrastructure.persistence.repository.CommissionSubmissionRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import com.lumintra.backend.iam.domain.service.EmployeeLookupService;
import com.lumintra.backend.payment.api.response.PaymentSessionResponse;
import com.lumintra.backend.payment.domain.model.CreatePaymentSessionCommand;
import com.lumintra.backend.payment.domain.model.PaymentTargetType;
import com.lumintra.backend.payment.domain.service.PaymentSessionPort;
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
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Seeds Flow 3 (Commission) custom pricing rules and end-to-end sample commission tickets
 * across every testable lifecycle status, payment session, attachment, draft review, deliverable,
 * and chat room state. Runs after IAM ({@code @Order(1)}) and base pricing ({@code @Order(5)}).
 */
@Component
@Order(6)
@RequiredArgsConstructor
public class CommissionFlowDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CommissionFlowDataSeeder.class);

    public static final String RULE_ADDON_EXTRAS = "ADDON_EXTRAS";
    public static final String RULE_EXTRA_VARIANTS = "EXTRA_VARIANTS";
    public static final String RULE_PALETTE_NOTES = "PALETTE_NOTES";
    public static final String RULE_GIF_EXPORT_PROFILE = "GIF_EXPORT_PROFILE";
    public static final String RULE_FRAME_COUNT = SystemPricingRules.FRAME_RANGE;
    public static final String ADDON_PARALLAX_EFFECT = "PARALLAX_EFFECT";
    static final Set<String> LEGACY_ADDON_OPTION_CODES = Set.of("SOURCE_FILE_ASEPRITE", "COMMERCIAL_LICENSE");
    private static final String ADDON_EXTRAS_DESCRIPTION =
            "Tùy chọn nâng cao: hiệu ứng chiều sâu nhiều lớp cho tác phẩm.";
    private static final String LEGACY_ADDON_EXTRAS_DESCRIPTION =
            "Các tùy chọn nâng cao: hiệu ứng chiều sâu, tệp nguồn thiết kế hoặc bản quyền thương mại.";

    private static final String PRIVATE_SEED_PREFIX = "commissions/seed/";
    public static final String DEC_DAILY_SENTINEL_TITLE = "Cá Koi Ánh Trăng Tuần Hoàn";
    private static final ZoneId REPORTING_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String SEED_CUSTOMER_2_EMAIL = "minhanh.nguyen@gmail.com";
    private static final String SEED_CUSTOMER_3_EMAIL = "quocbao.tran@gmail.com";
    private static final String SEED_CUSTOMER_4_EMAIL = "thaovy.le@gmail.com";
    private static final String SEED_DESIGNER_2_EMAIL = "hoangnam.le@gmail.com";
    private static final String SEED_DESIGNER_3_EMAIL = "khanhlinh.tran@gmail.com";
    private static final String SEED_DESIGNER_4_EMAIL = "ducanh.vu@gmail.com";

    private final CommissionPriceConfigRepository configRepository;
    private final CommissionPricingTierRepository tierRepository;
    private final CommissionRequestRepository commissionRequestRepository;
    private final CommissionAttachmentRepository attachmentRepository;
    private final CommissionSubmissionRepository submissionRepository;
    private final CommissionMessageRepository messageRepository;
    private final CommissionDrawingDeadlineRepository drawingDeadlineRepository;
    private final PricingInvariantValidator invariantValidator;
    private final CustomerLookupService customerLookupService;
    private final EmployeeLookupService employeeLookupService;
    private final PaymentSessionPort paymentSessionPort;
    private final ObjectMapper objectMapper;

    @Value("${app.seed.test-customer-email:}")
    private String customerEmail;

    @Value("${app.seed.test-staff-email:}")
    private String staffEmail;

    @Value("${app.seed.test-designer-email:}")
    private String designerEmail;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        log.info("Checking database for Flow 3 Commission seed data...");

        Map<String, CommissionPriceConfigEntity> configsByKey = loadActiveConfigsByKey();
        CommissionPricingTierEntity customTier = tierRepository.findByIsCustomTrueAndIsActiveTrue()
                .or(() -> tierRepository.findByTierCode("CUSTOM"))
                .orElse(null);

        if (customTier == null || !configsByKey.containsKey("FORMAT_TYPE") || !configsByKey.containsKey("MATRIX_SIZE")) {
            log.warn("Base Commission pricing configuration is missing. Skipping Flow 3 seeding.");
            return;
        }

        CommissionPriceOptionEntity animatedGifOption = findOption(configsByKey.get("FORMAT_TYPE"), "ANIMATED_GIF");
        seedCustomPricingRules(configsByKey, animatedGifOption);

        boolean seedBaseScenarios = commissionRequestRepository.count() == 0;
        boolean seedDecemberDaily = !commissionRequestRepository.existsByTitle(DEC_DAILY_SENTINEL_TITLE);
        CustomerProfileSnapshot customer = resolveCustomer();
        Long staffEmployeeId = resolveStaffEmployeeId();
        List<Long> designerEmployeeIds = resolveDesignerEmployeeIds();
        AtomicInteger designerCursor = new AtomicInteger(0);

        PricingContext pricingContext = new PricingContext(customTier, configsByKey);
        if (seedBaseScenarios) {
            if (customer == null || customer.customerId() == null) {
                log.warn("No customer profile found in database (email={}). Skipping Flow 3 sample ticket seeding.", customerEmail);
            } else {
                if (designerEmployeeIds.isEmpty()) {
                    log.warn("No active DESIGNER employee found; designer-stage commissions will remain unassigned and omit draft submissions.");
                }
                seedCommissionScenarios(customer.customerId(), staffEmployeeId, designerEmployeeIds, designerCursor, pricingContext);
            }
        }
        if (seedDecemberDaily) {
            if (customer == null || customer.customerId() == null) {
                log.warn("No customer profile found in database (email={}). Skipping December daily commission seeding.", customerEmail);
            } else {
                seedDecemberDailyCommissions(customer, staffEmployeeId, designerEmployeeIds, designerCursor, pricingContext);
            }
        }
        if (!seedBaseScenarios || !seedDecemberDaily) {
            repriceExistingCustomCommissionsIfNeeded(pricingContext);
        }

        log.info("Flow 3 Commission seed data verification complete [customerId={}] [staffId={}] [designerIds={}].",
                customer != null ? customer.customerId() : null, staffEmployeeId, designerEmployeeIds);
    }

    private Map<String, CommissionPriceConfigEntity> loadActiveConfigsByKey() {
        Map<String, CommissionPriceConfigEntity> byKey = new LinkedHashMap<>();
        List<CommissionPriceConfigEntity> configs = configRepository.findActiveWithActiveOptions();
        if (configs == null) {
            return byKey;
        }
        for (CommissionPriceConfigEntity config : configs) {
            if (config != null && config.getRuleKey() != null) {
                byKey.put(config.getRuleKey().toUpperCase(Locale.ROOT), config);
            }
        }
        return byKey;
    }

    private void seedCustomPricingRules(
            Map<String, CommissionPriceConfigEntity> configsByKey,
            CommissionPriceOptionEntity animatedGifOption) {

        CommissionPriceConfigEntity addonExtras = CommissionPriceConfigEntity.createCustom(
                RULE_ADDON_EXTRAS,
                "Tiện ích bổ sung",
                ADDON_EXTRAS_DESCRIPTION,
                SelectionType.MULTI_SELECT,
                UiType.CHECKBOX,
                false,
                null,
                null,
                false,
                4,
                null,
                List.of(
                        CommissionPriceOptionEntity.create(ADDON_PARALLAX_EFFECT, "Hiệu ứng chiều sâu nhiều lớp",
                                ModifierType.BASE_PERCENT, new BigDecimal("15.00"), false, 1)
                )
        );
        saveCustomRuleIfMissing(addonExtras, null, configsByKey);
        syncLegacyCustomOptionPrices(RULE_ADDON_EXTRAS, Map.of(
                "PARALLAX_EFFECT", new BigDecimal("15.00")
        ), Map.of(
                "PARALLAX_EFFECT", new BigDecimal("25.00")
        ), configsByKey);
        retireLegacyAddonOptions(configsByKey);

        deactivateLegacyExtraVariantsRule(configsByKey);

        CommissionPriceConfigEntity paletteNotes = CommissionPriceConfigEntity.createCustom(
                RULE_PALETTE_NOTES,
                "Ghi chú bảng màu và phong cách",
                "Nhập mã màu, tâm trạng hoặc chi tiết sáng tạo cho họa sĩ (không ảnh hưởng giá).",
                SelectionType.TEXT_INPUT,
                UiType.TEXT,
                false,
                null,
                null,
                false,
                6,
                null,
                List.of()
        );
        saveCustomRuleIfMissing(paletteNotes, null, configsByKey);

        if (animatedGifOption != null && animatedGifOption.getOptionId() != null) {
            CommissionPriceConfigEntity gifProfile = CommissionPriceConfigEntity.createCustom(
                    RULE_GIF_EXPORT_PROFILE,
                    "Cấu hình xuất ảnh động",
                    "Chọn tốc độ khung hình mục tiêu khi xuất tệp ảnh động cho tấm LED.",
                    SelectionType.SINGLE_SELECT,
                    UiType.DROPDOWN,
                    false,
                    null,
                    null,
                    false,
                    7,
                    animatedGifOption.getOptionId(),
                    List.of(
                            CommissionPriceOptionEntity.create("STANDARD_30FPS", "Ảnh động tiêu chuẩn 30 FPS",
                                    ModifierType.FLAT_ADD, new BigDecimal("0.00"), true, 1),
                            CommissionPriceOptionEntity.create("HIGH_LOOP_SMOOTH", "Lặp vô tận siêu mượt",
                                    ModifierType.FLAT_ADD, new BigDecimal("5000.00"), false, 2)
                    )
            );
            saveCustomRuleIfMissing(gifProfile, animatedGifOption, configsByKey);
            syncLegacyCustomOptionPrices(RULE_GIF_EXPORT_PROFILE, Map.of(
                    "HIGH_LOOP_SMOOTH", new BigDecimal("5000.00")
            ), Map.of(
                    "HIGH_LOOP_SMOOTH", new BigDecimal("15000.00")
            ), configsByKey);
        }
    }

    private void deactivateLegacyExtraVariantsRule(Map<String, CommissionPriceConfigEntity> configsByKey) {
        CommissionPriceConfigEntity existing = configsByKey.remove(RULE_EXTRA_VARIANTS);
        if (existing == null) {
            existing = configRepository.findByRuleKey(RULE_EXTRA_VARIANTS).orElse(null);
        }
        if (existing == null) {
            return;
        }
        boolean changed = existing.isActive();
        if (existing.isActive()) {
            existing.setActive(false);
        }
        if (existing.getOptions() != null) {
            for (CommissionPriceOptionEntity opt : existing.getOptions()) {
                if (opt.isActive()) {
                    opt.setActive(false);
                    changed = true;
                }
                if (opt.getBasePrice() != null && opt.getBasePrice().compareTo(BigDecimal.ZERO) > 0) {
                    opt.setBasePrice(BigDecimal.ZERO);
                    changed = true;
                }
            }
        }
        if (changed) {
            configRepository.save(existing);
            log.info("Deactivated legacy EXTRA_VARIANTS pricing rule.");
        }
    }

    private void syncLegacyCustomOptionPrices(
            String ruleKey,
            Map<String, BigDecimal> targetPricesByCode,
            Map<String, BigDecimal> legacyPricesByCode,
            Map<String, CommissionPriceConfigEntity> configsByKey) {
        CommissionPriceConfigEntity config = configsByKey.get(ruleKey.toUpperCase(Locale.ROOT));
        if (config == null || config.getOptions() == null) {
            return;
        }
        boolean changed = false;
        for (CommissionPriceOptionEntity opt : config.getOptions()) {
            String code = opt.getOptionCode() != null ? opt.getOptionCode().toUpperCase(Locale.ROOT) : "";
            BigDecimal legacy = legacyPricesByCode.get(code);
            BigDecimal target = targetPricesByCode.get(code);
            if (legacy != null && target != null && opt.getBasePrice() != null
                    && opt.getBasePrice().compareTo(legacy) == 0) {
                opt.setBasePrice(target);
                changed = true;
            }
        }
        if (changed) {
            CommissionPriceConfigEntity saved = configRepository.save(config);
            configsByKey.put(ruleKey.toUpperCase(Locale.ROOT), saved);
            log.info("Updated legacy pricing options for custom rule [ruleKey={}].", ruleKey);
        }
    }

    /**
     * Older databases seeded ADDON_EXTRAS with a source-file and a commercial-licence option. Only the
     * multi-layer depth effect is offered now, so the other seeded options are soft-deleted (past commission
     * snapshots keep their lines). Idempotent.
     */
    private void retireLegacyAddonOptions(Map<String, CommissionPriceConfigEntity> configsByKey) {
        String key = RULE_ADDON_EXTRAS.toUpperCase(Locale.ROOT);
        CommissionPriceConfigEntity addons = configsByKey.get(key);
        if (addons == null || addons.getOptions() == null) {
            return;
        }
        boolean changed = false;
        for (CommissionPriceOptionEntity option : addons.getOptions()) {
            if (option.isActive() && option.getOptionCode() != null
                    && LEGACY_ADDON_OPTION_CODES.contains(option.getOptionCode().toUpperCase(Locale.ROOT))) {
                option.setActive(false);
                option.setDefault(false);
                changed = true;
            }
        }
        if (changed) {
            if (addons.getDescription() != null && addons.getDescription().equals(LEGACY_ADDON_EXTRAS_DESCRIPTION)) {
                addons.setDescription(ADDON_EXTRAS_DESCRIPTION);
            }
            configsByKey.put(key, configRepository.save(addons));
            log.info("Retired legacy ADDON_EXTRAS options {}.", LEGACY_ADDON_OPTION_CODES);
        }
    }

    private void saveCustomRuleIfMissing(
            CommissionPriceConfigEntity candidate,
            CommissionPriceOptionEntity parentOption,
            Map<String, CommissionPriceConfigEntity> configsByKey) {
        String key = candidate.getRuleKey().toUpperCase(Locale.ROOT);
        if (configsByKey.containsKey(key) || configRepository.existsByRuleKeyIgnoreCase(candidate.getRuleKey())) {
            return;
        }
        invariantValidator.validateCustomRuleCreation(candidate);
        if (parentOption != null) {
            invariantValidator.validateParentOptionDependency(null, parentOption, id -> null);
        }
        CommissionPriceConfigEntity saved = configRepository.save(candidate);
        configsByKey.put(key, saved);
        log.info("Seeded custom commission pricing rule [ruleKey={}] [configId={}]", saved.getRuleKey(), saved.getConfigId());
    }

    private void seedCommissionScenarios(
            Long customerId,
            Long staffEmployeeId,
            List<Long> designerEmployeeIds,
            AtomicInteger designerCursor,
            PricingContext ctx) {
        Instant now = Instant.now();

        // 1. PENDING_REVIEW (Approve candidate) — full multi-primitive + 3-modifier breakdown
        CommissionRequestEntity pendingForApprove = saveCommission(
                customerId,
                "Chó Shiba Neon Lặp Vòng",
                "Chú chó Shiba phong cách ánh sáng neon chớp mắt dưới cơn mưa ánh sáng dùng cho tấm LED kính sau ô tô.",
                "64x32",
                CommissionStatus.PENDING_REVIEW,
                staffEmployeeId,
                null,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "ANIMATED_GIF"),
                        ctx.single("MATRIX_SIZE", "64x32"),
                        ctx.quantity(RULE_FRAME_COUNT, 4),
                        ctx.multi(RULE_ADDON_EXTRAS, List.of(ADDON_PARALLAX_EFFECT)),
                        ctx.text(RULE_PALETTE_NOTES, "#00FFCC xanh ngọc sáng, #FF00AA hồng cánh sen rực")
                )
        );
        attachReferences(pendingForApprove.getCommissionId(), List.of(
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "shiba-pose-ref.webp", "Ảnh tham khảo góc nghiêng đầu và dáng đeo kính của chó Shiba"),
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "cyber-palette.webp", "Bảng màu tâm trạng xanh ngọc và hồng rực")
        ));

        commissionRequestRepository.updateTimestampsForSeed(pendingForApprove.getCommissionId(), now.minus(5, ChronoUnit.HOURS), now.minus(5, ChronoUnit.HOURS));

        // 2. PENDING_REVIEW (Reject candidate) — separate ticket so staff can test both /approve and /reject
        CommissionRequestEntity pendingForReject = saveCommission(
                customerId,
                "Biểu Tượng Xe Thể Thao RX-7",
                "Tranh pixel dáng đuôi xe thể thao với dải đèn hậu phát sáng rực rỡ.",
                "64x64",
                CommissionStatus.PENDING_REVIEW,
                staffEmployeeId,
                null,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "STATIC_IMAGE"),
                        ctx.single("MATRIX_SIZE", "64x64")
                )
        );
        attachReferences(pendingForReject.getCommissionId(), List.of(
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "rx7-tail-lights.webp", "Ảnh tham khảo dải đèn hậu phát sáng")
        ));

        commissionRequestRepository.updateTimestampsForSeed(pendingForReject.getCommissionId(), now.minus(2, ChronoUnit.HOURS), now.minus(2, ChronoUnit.HOURS));

        // 3. PENDING_PAYMENT — creates a real PaymentSessionPort transaction for payment polling & webhook tests
        CommissionRequestEntity pendingPayment = saveCommission(
                customerId,
                "Hoa Anh Đào Đêm Trăng",
                "Cánh hoa anh đào rơi nhẹ trên nền núi đêm tối giản.",
                "32x32",
                CommissionStatus.PENDING_PAYMENT,
                staffEmployeeId,
                null,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "ANIMATED_GIF"),
                        ctx.single("MATRIX_SIZE", "32x32"),
                        ctx.quantity(RULE_FRAME_COUNT, 3),
                        ctx.single(RULE_GIF_EXPORT_PROFILE, "STANDARD_30FPS")
                )
        );
        attachReferences(pendingPayment.getCommissionId(), List.of(
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "sakura-mood.webp", "Tông màu hồng hoa anh đào trên nền chàm đêm")
        ));
        PaymentSessionResponse paymentSession = paymentSessionPort.createSession(new CreatePaymentSessionCommand(
                PaymentTargetType.COMMISSION_INITIAL,
                pendingPayment.getCommissionId(),
                customerId,
                pendingPayment.getInitialPrice(),
                ApproveCommissionRequestUseCase.DEFAULT_QUOTE_EXPIRATION
        ));
        pendingPayment.setActivePaymentCode(paymentSession.paymentCode());
        pendingPayment.setQuoteExpiresAt(paymentSession.expiresAt() != null
                ? paymentSession.expiresAt()
                : now.plus(ApproveCommissionRequestUseCase.DEFAULT_QUOTE_EXPIRATION));
        commissionRequestRepository.save(pendingPayment);

        commissionRequestRepository.updateTimestampsForSeed(pendingPayment.getCommissionId(), now.minus(6, ChronoUnit.HOURS), now);

        // 4. PAID — ready for POST /api/management/commissions/{id}/assign + active chat room
        CommissionRequestEntity paidUnassigned = saveCommission(
                customerId,
                "Đường Chân Trời Hoàng Hôn Cổ Điển",
                "Đường chân trời lưới phong cách cổ điển thập niên 80 với các dải hoàng hôn nhấp nháy.",
                "64x32",
                CommissionStatus.PAID,
                staffEmployeeId,
                null,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "ANIMATED_GIF"),
                        ctx.single("MATRIX_SIZE", "64x32"),
                        ctx.quantity(RULE_FRAME_COUNT, 4)
                )
        );
        addSystemUnlockMessage(paidUnassigned, now.minus(4, ChronoUnit.HOURS));
        addChatMessage(paidUnassigned.getCommissionId(), customerId, CommissionMessageSenderRole.CUSTOMER,
                CommissionMessageType.TEXT, "Mình đã thanh toán xong! Khi nào có họa sĩ nhận yêu cầu thì báo mình nhé.", null, null, now.minus(3, ChronoUnit.HOURS));

        commissionRequestRepository.updateTimestampsForSeed(paidUnassigned.getCommissionId(), now.minus(6, ChronoUnit.HOURS), now.minus(4, ChronoUnit.HOURS));

        // 5. IN_PROGRESS — active designer assignment + rich Customer/Staff/Image chat history
        Long inProgressDesignerId = nextDesignerId(designerEmployeeIds, designerCursor);
        CommissionRequestEntity inProgress = saveCommission(
                customerId,
                "Mặt Nạ Oni Ngọn Lửa Rực Sáng",
                "Mặt nạ Oni phát sáng với tia mắt xanh ngọc và đỏ thẫm chuyển động cùng hiệu ứng ngọn lửa nhẹ.",
                "64x64",
                CommissionStatus.IN_PROGRESS,
                staffEmployeeId,
                inProgressDesignerId,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "ANIMATED_GIF"),
                        ctx.single("MATRIX_SIZE", "64x64"),
                        ctx.quantity(RULE_FRAME_COUNT, 6),
                        ctx.text(RULE_PALETTE_NOTES, "Đỏ thẫm #E11D48 và Tím điện #7C3AED")
                )
        );
        startDrawing(inProgress, now.minus(12, ChronoUnit.HOURS), null);
        attachReferences(inProgress.getCommissionId(), List.of(
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "oni-front.webp", "Dáng sừng và phần hàm của mặt nạ"),
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "oni-glow.webp", "Cường độ ánh sáng phát ra ở phần mắt")
        ));
        addSystemUnlockMessage(inProgress, now.minus(14, ChronoUnit.HOURS));
        addChatMessage(inProgress.getCommissionId(), customerId, CommissionMessageSenderRole.CUSTOMER,
                CommissionMessageType.TEXT, "Nhờ họa sĩ làm phần sừng sáng dịu hơn đôi mắt một chút để tạo độ tương phản tốt hơn nhé?", null, null, now.minus(11, ChronoUnit.HOURS));
        if (staffEmployeeId != null) {
            addChatMessage(inProgress.getCommissionId(), staffEmployeeId, CommissionMessageSenderRole.STAFF,
                    CommissionMessageType.TEXT, "Đã ghi nhận! Họa sĩ pixel bên mình đang dựng khung hình chuyển động 64x64 rồi ạ.", null, null, now.minus(10, ChronoUnit.HOURS));
        }
        addChatMessage(inProgress.getCommissionId(), customerId, CommissionMessageSenderRole.CUSTOMER,
                CommissionMessageType.IMAGE, "Mình gửi kèm bảng dải màu chính xác.", PRIVATE_SEED_PREFIX + "oni-swatch.webp", null, now.minus(9, ChronoUnit.HOURS));

        commissionRequestRepository.updateTimestampsForSeed(inProgress.getCommissionId(), now.minus(20, ChronoUnit.HOURS), now.minus(12, ChronoUnit.HOURS));

        // 6. INTERNAL_REVIEW — contains PENDING_STAFF_REVIEW draft (hidden from customer GET /{id}, visible in management)
        Long internalReviewDesignerId = nextDesignerId(designerEmployeeIds, designerCursor);
        CommissionRequestEntity internalReview = saveCommission(
                customerId,
                "Bóng Ma Trò Chơi Cổ Điển",
                "Bóng ma phong cách máy trò chơi cổ điển kèm hiệu ứng vệt nhiễu kỹ thuật số.",
                "64x32",
                CommissionStatus.INTERNAL_REVIEW,
                staffEmployeeId,
                internalReviewDesignerId,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "STATIC_IMAGE"),
                        ctx.single("MATRIX_SIZE", "64x32")
                )
        );
        startDrawing(internalReview, now.minus(60, ChronoUnit.HOURS), now.minus(14, ChronoUnit.HOURS));
        addSystemUnlockMessage(internalReview, now.minus(62, ChronoUnit.HOURS));
        if (staffEmployeeId != null) {
            addChatMessage(internalReview.getCommissionId(), staffEmployeeId, CommissionMessageSenderRole.STAFF,
                    CommissionMessageType.TEXT, "Bản nháp tác phẩm của bạn hiện đang được kiểm duyệt chất lượng nội bộ.", null, null, now.minus(13, ChronoUnit.HOURS));
        }
        if (internalReviewDesignerId != null) {
            saveSubmission(internalReview.getCommissionId(), internalReviewDesignerId, 1,
                    PRIVATE_SEED_PREFIX + "ghost-chaser-v1.webp",
                    "Bản dựng dáng pixel sạch đầu tiên căn lề an toàn 64x32.",
                    CommissionSubmissionStatus.PENDING_STAFF_REVIEW, null, null, null, null,
                    now.minus(14, ChronoUnit.HOURS));
        }

        commissionRequestRepository.updateTimestampsForSeed(internalReview.getCommissionId(), now.minus(70, ChronoUnit.HOURS), now.minus(14, ChronoUnit.HOURS));

        // 7. INTERNAL_REVISION_REQUIRED — designer queue visibility + internal STAFF_REJECTED draft note
        Long internalRevisionDesignerId = nextDesignerId(designerEmployeeIds, designerCursor);
        CommissionRequestEntity internalRevision = saveCommission(
                customerId,
                "Lõi Năng Lượng Mecha",
                "Biểu tượng lõi năng lượng Mecha tương lai nhỏ gọn với độ tương phản cao trên tấm LED.",
                "32x32",
                CommissionStatus.INTERNAL_REVISION_REQUIRED,
                staffEmployeeId,
                internalRevisionDesignerId,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "STATIC_IMAGE"),
                        ctx.single("MATRIX_SIZE", "32x32")
                )
        );
        startDrawing(internalRevision, now.minus(66, ChronoUnit.HOURS), now.minus(20, ChronoUnit.HOURS));
        // Sent back two hours ago: the designer's deadline is earlier than the one the customer sees
        internalRevision.requestInternalRevision(now.minus(2, ChronoUnit.HOURS));
        commissionRequestRepository.save(internalRevision);
        addSystemUnlockMessage(internalRevision, now.minus(68, ChronoUnit.HOURS));
        addChatMessage(internalRevision.getCommissionId(), customerId, CommissionMessageSenderRole.CUSTOMER,
                CommissionMessageType.TEXT, "Nhờ giữ phần lõi ở giữa thật trắng sáng để nổi bật vào ban đêm nhé.", null, null, now.minus(67, ChronoUnit.HOURS));
        if (internalRevisionDesignerId != null) {
            saveSubmission(internalRevision.getCommissionId(), internalRevisionDesignerId, 1,
                    PRIVATE_SEED_PREFIX + "mecha-core.webp",
                    "Bản nháp nội bộ đầu tiên gửi kiểm tra chất lượng.",
                    CommissionSubmissionStatus.STAFF_REJECTED,
                    staffEmployeeId,
                    "Viền ngoài hơi mờ trên trình mô phỏng tấm LED; cần tăng độ sáng thêm 20% và làm dày nét viền.",
                    now.minus(2, ChronoUnit.HOURS),
                    null,
                    now.minus(20, ChronoUnit.HOURS));
        }

        commissionRequestRepository.updateTimestampsForSeed(internalRevision.getCommissionId(), now.minus(76, ChronoUnit.HOURS), now.minus(2, ChronoUnit.HOURS));

        // 8. PREVIEW_DELIVERED — customer sees v2 STAFF_APPROVED + DELIVERABLE_CARD; management sees both v1 & v2
        Long previewDeliveredDesignerId = nextDesignerId(designerEmployeeIds, designerCursor);
        CommissionRequestEntity previewDelivered = saveCommission(
                customerId,
                "Đồng Hồ Đo Tua Máy Xe",
                "Cặp đồng hồ đo tua máy xe thể thao chuyển động quét kim mượt mà.",
                "64x64",
                CommissionStatus.PREVIEW_DELIVERED,
                staffEmployeeId,
                previewDeliveredDesignerId,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "ANIMATED_GIF"),
                        ctx.single("MATRIX_SIZE", "64x64"),
                        ctx.quantity(RULE_FRAME_COUNT, 4),
                        ctx.single(RULE_GIF_EXPORT_PROFILE, "HIGH_LOOP_SMOOTH")
                )
        );
        startDrawing(previewDelivered, now.minus(80, ChronoUnit.HOURS), now.minus(40, ChronoUnit.HOURS));
        previewDelivered.setAutoCompleteAt(now.minus(9, ChronoUnit.HOURS).plus(PostDeliverableCardUseCase.AUTO_COMPLETE_WINDOW));
        commissionRequestRepository.save(previewDelivered);
        addSystemUnlockMessage(previewDelivered, now.minus(82, ChronoUnit.HOURS));
        addChatMessage(previewDelivered.getCommissionId(), customerId, CommissionMessageSenderRole.CUSTOMER,
                CommissionMessageType.TEXT, "Rất mong chờ được xem tốc độ quét kim của bản thiết kế!", null, null, now.minus(81, ChronoUnit.HOURS));
        if (previewDeliveredDesignerId != null) {
            saveSubmission(previewDelivered.getCommissionId(), previewDeliveredDesignerId, 1,
                    PRIVATE_SEED_PREFIX + "turbo-gauges-v1.webp",
                    "Bản nháp phiên bản 1 đủ 4 khung hình.",
                    CommissionSubmissionStatus.STAFF_REJECTED,
                    staffEmployeeId,
                    "Kim đồng hồ bị khựng giữa khung hình 2 và 3; cần làm mượt chuyển động hơn.",
                    now.minus(1, ChronoUnit.DAYS),
                    null,
                    now.minus(40, ChronoUnit.HOURS));
            CommissionSubmissionEntity approvedV2 = saveSubmission(previewDelivered.getCommissionId(), previewDeliveredDesignerId, 2,
                    PRIVATE_SEED_PREFIX + "turbo-gauges-v2.webp",
                    "Đã làm mượt chuyển động quét 4 khung hình ở 30 FPS với vùng cảnh báo đỏ/cam sắc nét.",
                    CommissionSubmissionStatus.STAFF_APPROVED,
                    staffEmployeeId,
                    "Đạt kiểm duyệt chất lượng — vòng lặp mượt mà không bị khựng.",
                    now.minus(9, ChronoUnit.HOURS),
                    now.minus(9, ChronoUnit.HOURS),
                    now.minus(12, ChronoUnit.HOURS));
            previewDelivered.setApprovedSubmissionId(approvedV2.getSubmissionId());
            commissionRequestRepository.save(previewDelivered);
            addChatMessage(
                    previewDelivered.getCommissionId(),
                    staffEmployeeId != null ? staffEmployeeId : previewDeliveredDesignerId,
                    CommissionMessageSenderRole.STAFF,
                    CommissionMessageType.DELIVERABLE_CARD,
                    "Bản xem trước phiên bản 2 đã vượt qua kiểm duyệt chất lượng và sẵn sàng chờ bạn phê duyệt.",
                    approvedV2.getImageUrl(),
                    deliverableMetadataJson(approvedV2),
                    now.minus(9, ChronoUnit.HOURS)
            );
        }

        commissionRequestRepository.updateTimestampsForSeed(previewDelivered.getCommissionId(), now.minus(92, ChronoUnit.HOURS), now.minus(9, ChronoUnit.HOURS));

        // 9. COMPLETED — final approved submission linked via approvedSubmissionId, closed chat
        Long completedDesignerId = nextDesignerId(designerEmployeeIds, designerCursor);
        CommissionRequestEntity completed = saveCommission(
                customerId,
                "Cáo Ánh Sáng Đồng Hành",
                "Hoạt ảnh chờ chú cáo ánh sáng tối giản trang trí kính bên xe.",
                "64x32",
                CommissionStatus.COMPLETED,
                staffEmployeeId,
                completedDesignerId,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "STATIC_IMAGE"),
                        ctx.single("MATRIX_SIZE", "64x32"),
                        ctx.multi(RULE_ADDON_EXTRAS, List.of(ADDON_PARALLAX_EFFECT))
                )
        );
        startDrawing(completed, now.minus(168, ChronoUnit.HOURS), now.minus(126, ChronoUnit.HOURS));
        addSystemUnlockMessage(completed, now.minus(171, ChronoUnit.HOURS));
        if (completedDesignerId != null) {
            CommissionSubmissionEntity accepted = saveSubmission(completed.getCommissionId(), completedDesignerId, 1,
                    PRIVATE_SEED_PREFIX + "hologram-fox-final.webp",
                    "Bản hoàn thiện cuối cùng nhân vật cáo ánh sáng 64x32.",
                    CommissionSubmissionStatus.CUSTOMER_ACCEPTED,
                    staffEmployeeId,
                    "Đã duyệt để bàn giao cho khách hàng.",
                    now.minus(108, ChronoUnit.HOURS),
                    now.minus(108, ChronoUnit.HOURS),
                    now.minus(126, ChronoUnit.HOURS));
            completed.setApprovedSubmissionId(accepted.getSubmissionId());
            commissionRequestRepository.save(completed);
            addChatMessage(
                    completed.getCommissionId(),
                    staffEmployeeId != null ? staffEmployeeId : completedDesignerId,
                    CommissionMessageSenderRole.STAFF,
                    CommissionMessageType.DELIVERABLE_CARD,
                    "Tác phẩm hoàn thiện đã được bàn giao và khách hàng đã nghiệm thu.",
                    accepted.getImageUrl(),
                    deliverableMetadataJson(accepted),
                    now.minus(96, ChronoUnit.HOURS)
            );
        }

        commissionRequestRepository.updateTimestampsForSeed(completed.getCommissionId(), now.minus(192, ChronoUnit.HOURS), now.minus(96, ChronoUnit.HOURS));

        // 10. CANCELLED — rejected during initial intake with rejectionReason populated
        CommissionRequestEntity cancelled = saveCommission(
                customerId,
                "Sao Chép Logo Hãng Xe",
                "Yêu cầu vẽ lại y hệt logo thương hiệu của hãng xe thương mại.",
                "32x32",
                CommissionStatus.CANCELLED,
                staffEmployeeId,
                null,
                0,
                ctx.buildBreakdown(
                        ctx.single("FORMAT_TYPE", "STATIC_IMAGE"),
                        ctx.single("MATRIX_SIZE", "32x32")
                )
        );
        cancelled.setRejectionReason("Ảnh tham khảo gửi lên chứa tài sản thương hiệu đã đăng ký bản quyền nhưng không có giấy phép sử dụng thương mại.");
        commissionRequestRepository.save(cancelled);
        attachReferences(cancelled.getCommissionId(), List.of(
                new AttachmentSeed(PRIVATE_SEED_PREFIX + "rejected-logo.webp", "Ảnh tham khảo logo có bản quyền")
        ));
        commissionRequestRepository.updateTimestampsForSeed(cancelled.getCommissionId(), now.minus(48, ChronoUnit.HOURS), now.minus(45, ChronoUnit.HOURS));
    }

    /**
     * One commission per December day. Each one follows the real deadlines (2 days to draw, 1 day to review) and stops
     * at the step it would have reached by now, so only the last few days are still being worked on.
     */
    private void seedDecemberDailyCommissions(
            CustomerProfileSnapshot primaryCustomer,
            Long staffEmployeeId,
            List<Long> designerEmployeeIds,
            AtomicInteger designerCursor,
            PricingContext ctx) {
        Instant now = Instant.now();
        LocalDate todayVn = LocalDate.ofInstant(now, REPORTING_ZONE);
        // Outside December the latest December is last year's; this year's would lie in the future.
        boolean isDecember = todayVn.getMonthValue() == 12;
        YearMonth decYm = YearMonth.of(isDecember ? todayVn.getYear() : todayVn.getYear() - 1, 12);
        int maxDay = isDecember ? todayVn.getDayOfMonth() : decYm.lengthOfMonth();

        List<CustomerProfileSnapshot> customerPool = resolveCustomerPool(primaryCustomer);
        List<DecemberCommissionSpec> specs = buildDecemberCommissionSpecs();

        for (int day = 1; day <= maxDay; day++) {
            DecemberCommissionSpec spec = specs.get((day - 1) % specs.size());
            String title = day <= specs.size()
                    ? spec.title()
                    : spec.title() + " (Ngày " + day + ")";
            CustomerProfileSnapshot targetCustomer = customerPool.get((day - 1) % customerPool.size());
            DailyTimeline timeline = DailyTimeline.of(
                    decYm.atDay(day).atStartOfDay(REPORTING_ZONE).toInstant(), spec, now);

            ComputedBreakdown breakdown = spec.animated()
                    ? ctx.buildBreakdown(
                            ctx.single("FORMAT_TYPE", "ANIMATED_GIF"),
                            ctx.single("MATRIX_SIZE", spec.matrixSize()),
                            ctx.quantity(RULE_FRAME_COUNT, spec.frameCount()),
                            ctx.multi(RULE_ADDON_EXTRAS, spec.addons()))
                    : ctx.buildBreakdown(
                            ctx.single("FORMAT_TYPE", "STATIC_IMAGE"),
                            ctx.single("MATRIX_SIZE", spec.matrixSize()),
                            ctx.multi(RULE_ADDON_EXTRAS, spec.addons()));

            Long designerId = timeline.status() == CommissionStatus.PAID
                    ? null
                    : nextDesignerId(designerEmployeeIds, designerCursor);
            CommissionRequestEntity saved = saveCommission(
                    targetCustomer.customerId(),
                    title,
                    spec.description(),
                    spec.matrixSize(),
                    timeline.status(),
                    staffEmployeeId,
                    designerId,
                    timeline.revisionRounds(),
                    breakdown
            );
            addSystemUnlockMessage(saved, timeline.paidAt());
            if (designerId != null) {
                seedDrawingRounds(saved, designerId, staffEmployeeId, spec, timeline, now);
            }
            commissionRequestRepository.updateTimestampsForSeed(
                    saved.getCommissionId(), timeline.createdAt(), timeline.lastEventAt(now));
        }

        log.info("Seeded {} December daily commissions evenly across days 1..{} of {} (designers={}).",
                maxDay, maxDay, decYm, designerEmployeeIds.size());
    }

    /** The first drawing, then one more version per customer revision. */
    private void seedDrawingRounds(
            CommissionRequestEntity commission,
            Long designerId,
            Long staffEmployeeId,
            DecemberCommissionSpec spec,
            DailyTimeline timeline,
            Instant now) {
        boolean submitted = !timeline.submittedAt().isAfter(now);
        startDrawing(commission, timeline.assignedAt(), submitted ? timeline.submittedAt() : null);
        if (!submitted) {
            return;
        }

        CommissionSubmissionEntity latest = null;
        for (int round = 0; round <= timeline.revisionRounds(); round++) {
            Instant submittedAt = timeline.submittedAt().plus(DailyTimeline.REVISION_ROUND.multipliedBy(round));
            Instant reviewedAt = submittedAt.plus(DailyTimeline.REVIEW);
            boolean reviewed = !reviewedAt.isAfter(now);
            boolean last = round == timeline.revisionRounds();
            if (round > 0) {
                saveDrawingDeadline(commission, submittedAt.plus(2, ChronoUnit.HOURS), submittedAt);
            }
            CommissionSubmissionStatus submissionStatus = !reviewed
                    ? CommissionSubmissionStatus.PENDING_STAFF_REVIEW
                    : last && timeline.status() == CommissionStatus.COMPLETED
                            ? CommissionSubmissionStatus.CUSTOMER_ACCEPTED
                            : CommissionSubmissionStatus.STAFF_APPROVED;
            latest = saveSubmission(
                    commission.getCommissionId(),
                    designerId,
                    round + 1,
                    spec.submissionImageUrl(),
                    round == 0
                            ? "Bản vẽ theo kích thước " + spec.matrixSize() + "."
                            : "Đã chỉnh theo góp ý lần " + round + " của khách.",
                    submissionStatus,
                    reviewed ? staffEmployeeId : null,
                    reviewed ? "Đạt kiểm duyệt nội bộ." : null,
                    reviewed ? reviewedAt : null,
                    reviewed ? reviewedAt : null,
                    submittedAt
            );
            if (reviewed) {
                addChatMessage(
                        commission.getCommissionId(),
                        staffEmployeeId != null ? staffEmployeeId : designerId,
                        CommissionMessageSenderRole.STAFF,
                        CommissionMessageType.DELIVERABLE_CARD,
                        "Bản xem trước phiên bản " + (round + 1) + " đã vượt qua kiểm duyệt chất lượng.",
                        latest.getImageUrl(),
                        deliverableMetadataJson(latest),
                        reviewedAt
                );
            }
        }

        if (timeline.status() == CommissionStatus.INTERNAL_REVIEW) {
            return;
        }
        commission.setApprovedSubmissionId(latest.getSubmissionId());
        if (timeline.status() == CommissionStatus.PREVIEW_DELIVERED) {
            commission.setAutoCompleteAt(
                    timeline.deliveredAt().plus(PostDeliverableCardUseCase.AUTO_COMPLETE_WINDOW));
        }
        // Revisions beyond the free ones cost 10% of the initial price each, as when a customer confirms them.
        int paidRounds = timeline.revisionRounds() - commission.getMaxRevisions();
        if (paidRounds > 0) {
            BigDecimal fee = commission.getInitialPrice()
                    .multiply(new BigDecimal("0.10"))
                    .setScale(2, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(paidRounds));
            commission.setExtraRevisionFee(fee);
            commission.setTotalPrice(commission.getInitialPrice().add(fee));
        }
        commissionRequestRepository.save(commission);
    }

    /**
     * Assigns the designer at {@code assignedAt} with the usual 2 days to draw. A drawing already handed in moves the
     * commission to its review deadline; a late one flags the designer and gives the customer a free revision.
     */
    private void startDrawing(CommissionRequestEntity commission, Instant assignedAt, Instant submittedAt) {
        Instant dueAt = CommissionDeadlinePolicy.drawingDueAt(assignedAt);
        commission.setSlaDueAt(submittedAt == null
                ? dueAt : CommissionDeadlinePolicy.reviewDueAt(dueAt, submittedAt));
        if (commission.getAssignedDesignerId() != null && saveDrawingDeadline(commission, dueAt, submittedAt)) {
            commission.grantLateRevision();
            saveMessage(CommissionMessageEntity.createSystemMessage(
                    commission.getCommissionId(), CommissionDeadlineMessages.LATE_DRAWING_COMPENSATION), dueAt);
        }
        commissionRequestRepository.save(commission);
    }

    /** @return {@code true} when the drawing was handed in after {@code dueAt} */
    private boolean saveDrawingDeadline(CommissionRequestEntity commission, Instant dueAt, Instant submittedAt) {
        CommissionDrawingDeadlineEntity deadline = CommissionDrawingDeadlineEntity.open(
                commission.getCommissionId(), commission.getAssignedDesignerId(), dueAt);
        boolean late = submittedAt != null && deadline.markLateIfMissed(submittedAt);
        if (submittedAt != null) {
            deadline.submit(submittedAt);
        }
        drawingDeadlineRepository.save(deadline);
        return late;
    }

    private List<CustomerProfileSnapshot> resolveCustomerPool(CustomerProfileSnapshot primaryCustomer) {
        List<CustomerProfileSnapshot> pool = new ArrayList<>();
        pool.add(primaryCustomer);
        customerLookupService.findProfileByEmail(SEED_CUSTOMER_2_EMAIL).ifPresent(pool::add);
        customerLookupService.findProfileByEmail(SEED_CUSTOMER_3_EMAIL).ifPresent(pool::add);
        customerLookupService.findProfileByEmail(SEED_CUSTOMER_4_EMAIL).ifPresent(pool::add);
        return pool;
    }

    private List<DecemberCommissionSpec> buildDecemberCommissionSpecs() {
        return List.of(
                new DecemberCommissionSpec(
                        DEC_DAILY_SENTINEL_TITLE,
                        "Đôi cá Koi bơi vòng tròn ánh bạc trên nền xanh đêm dùng cho LED kính hậu.",
                        "64x32", true, 4, List.of(),
                        false, false, 0, PRIVATE_SEED_PREFIX + "koi-moonlight-final.webp"),
                new DecemberCommissionSpec(
                        "Đèn Lồng Phố Cổ Lung Linh",
                        "Chuỗi đèn lồng đỏ vàng nhấp nháy nhẹ nhàng phong cách lễ hội cuối năm.",
                        "32x32", true, 3, List.of(ADDON_PARALLAX_EFFECT),
                        false, false, 1, PRIVATE_SEED_PREFIX + "lantern-street-final.webp"),
                new DecemberCommissionSpec(
                        "Tia Chớp Tím Cyberpunk",
                        "Hiệu ứng tia sét neon tím chạy dọc khung viền ma trận 64x64.",
                        "64x64", true, 6, List.of(ADDON_PARALLAX_EFFECT),
                        true, false, 0, PRIVATE_SEED_PREFIX + "cyber-lightning-final.webp"),
                new DecemberCommissionSpec(
                        "Mèo Thần Tài Vẫy Tay",
                        "Biểu tượng mèo may mắn phong cách pixel sắc nét gắn kính hậu ô tô.",
                        "64x32", true, 4, List.of(),
                        false, false, 0, PRIVATE_SEED_PREFIX + "lucky-cat-final.webp"),
                new DecemberCommissionSpec(
                        "Cánh Quạt Turbo Phát Sáng",
                        "Cánh quạt tua-bin xoay đều kèm vệt sáng xanh ngọc cho màn hình kính xe.",
                        "64x64", true, 4, List.of(),
                        false, false, 0, PRIVATE_SEED_PREFIX + "turbo-gauges-v2.webp"),
                new DecemberCommissionSpec(
                        "Bảng Tên Quán Cà Phê Đêm",
                        "Ly cà phê bốc khói phong cách tối giản có viền chữ phát sáng.",
                        "64x32", false, 0, List.of(),
                        false, false, 2, PRIVATE_SEED_PREFIX + "night-cafe-sign-final.webp"),
                new DecemberCommissionSpec(
                        "Rồng Lửa Pixel Cuộn Tròn",
                        "Linh vật rồng phong cách arcade chuyển động rực lửa 64x64.",
                        "64x64", true, 6, List.of(ADDON_PARALLAX_EFFECT),
                        true, false, 0, PRIVATE_SEED_PREFIX + "fire-dragon-v1.webp"),
                new DecemberCommissionSpec(
                        "Đuôi Xe Đua Drift Ban Đêm",
                        "Hoạt ảnh dải đèn hậu đỏ chạy vệt tốc độ dùng cho LED sau kính xe.",
                        "64x32", true, 4, List.of(),
                        false, false, 0, PRIVATE_SEED_PREFIX + "rx7-drift-pixel-final.webp"),
                new DecemberCommissionSpec(
                        "Bầu Trời Sao Băng Mùa Đông",
                        "Khung cảnh sao băng lướt qua dãy núi tuyết tối giản tông xanh lạnh.",
                        "32x32", true, 4, List.of(ADDON_PARALLAX_EFFECT),
                        false, false, 0, PRIVATE_SEED_PREFIX + "sakura-mood.webp"),
                new DecemberCommissionSpec(
                        "Huy Hiệu Mecha Khiên Năng Lượng",
                        "Huy hiệu giáp chiến cơ với viền sáng tương phản cao.",
                        "64x64", false, 0, List.of(),
                        false, true, 0, PRIVATE_SEED_PREFIX + "mecha-core.webp"),
                new DecemberCommissionSpec(
                        "Đồng Hồ Đếm Ngược Năm Mới",
                        "Hiệu ứng pháo hoa pixel kết hợp khung số đếm ngược rực rỡ.",
                        "64x32", true, 6, List.of(),
                        true, false, 0, PRIVATE_SEED_PREFIX + "turbo-gauges-v1.webp"),
                new DecemberCommissionSpec(
                        "Sóng Âm Nhạc Sàn Disco",
                        "Cột sóng âm thanh nhảy nhịp theo phong cách điện tử retro.",
                        "32x32", true, 4, List.of(ADDON_PARALLAX_EFFECT),
                        false, false, 0, PRIVATE_SEED_PREFIX + "disco-equalizer-final.webp")
        );
    }

    private void repriceExistingCustomCommissionsIfNeeded(PricingContext ctx) {
        if (ctx.tier.getBasePrice() == null || ctx.tier.getBasePrice().compareTo(new BigDecimal("10000.00")) != 0) {
            return;
        }
        List<CommissionRequestEntity> existing = commissionRequestRepository.findAll();
        if (existing == null || existing.isEmpty()) {
            return;
        }
        List<CommissionRequestEntity> updatedEntities = new ArrayList<>();
        for (CommissionRequestEntity req : existing) {
            if (!"CUSTOM".equalsIgnoreCase(req.getTierCode()) || req.getPriceBreakdownJson() == null) {
                continue;
            }
            try {
                CommissionPriceBreakdownSnapshot snap = objectMapper.readValue(
                        req.getPriceBreakdownJson(), CommissionPriceBreakdownSnapshot.class);
                if (snap.basePrice() == null
                        || snap.basePrice().compareTo(new BigDecimal("100000.00")) != 0
                        || snap.selections() == null) {
                    continue;
                }
                List<SelectionSeed> seeds = new ArrayList<>();
                for (RuleSelectionSnapshot sel : snap.selections()) {
                    if (sel.ruleKey() == null || RULE_EXTRA_VARIANTS.equalsIgnoreCase(sel.ruleKey())) {
                        continue;
                    }
                    if (RULE_FRAME_COUNT.equalsIgnoreCase(sel.ruleKey()) && sel.selectionType() != SelectionType.QUANTITY) {
                        String rangeCode = sel.selectedOptions() == null || sel.selectedOptions().isEmpty()
                                ? null : sel.selectedOptions().get(0).optionCode();
                        seeds.add(ctx.quantity(RULE_FRAME_COUNT, legacyFrameCount(rangeCode)));
                    } else if (sel.selectionType() == SelectionType.TEXT_INPUT) {
                        seeds.add(ctx.text(sel.ruleKey(), sel.textValue()));
                    } else if (sel.selectionType() == SelectionType.QUANTITY) {
                        seeds.add(ctx.quantity(sel.ruleKey(), sel.quantity() != null ? sel.quantity() : 0));
                    } else if (sel.selectionType() == SelectionType.MULTI_SELECT) {
                        List<String> codes = sel.selectedOptions() == null ? List.of() : sel.selectedOptions().stream()
                                .map(OptionSnapshot::optionCode)
                                .filter(Objects::nonNull)
                                .toList();
                        seeds.add(ctx.multi(sel.ruleKey(), codes));
                    } else if (sel.selectedOptions() != null && !sel.selectedOptions().isEmpty()) {
                        String optionCode = sel.selectedOptions().get(0).optionCode();
                        if ("MATRIX_SIZE".equalsIgnoreCase(sel.ruleKey()) && "32x64".equalsIgnoreCase(optionCode)) {
                            optionCode = "64x32";
                        }
                        seeds.add(ctx.single(sel.ruleKey(), optionCode));
                    }
                }
                ComputedBreakdown recalculated = ctx.buildBreakdown(seeds.toArray(SelectionSeed[]::new));
                req.setInitialPrice(recalculated.totalPrice());
                req.setPriceBreakdownJson(recalculated.json());
                BigDecimal extraFee = BigDecimal.ZERO;
                if (req.getExtraRevisionFee() != null && req.getExtraRevisionFee().compareTo(BigDecimal.ZERO) > 0) {
                    extraFee = recalculated.totalPrice()
                            .multiply(new BigDecimal("0.10"))
                            .setScale(0, RoundingMode.HALF_UP)
                            .setScale(2, RoundingMode.HALF_UP);
                    req.setExtraRevisionFee(extraFee);
                }
                req.setTotalPrice(recalculated.totalPrice().add(extraFee));
                updatedEntities.add(req);
            } catch (Exception ex) {
                log.warn("Skipped repricing commission [commissionId={}] due to unreadable breakdown.", req.getCommissionId(), ex);
            }
        }
        if (!updatedEntities.isEmpty()) {
            commissionRequestRepository.saveAll(updatedEntities);
            log.info("Repriced {} existing CUSTOM commission requests to match updated starter pricing.", updatedEntities.size());
        }
    }

    /** Frame count standing in for a retired frame-range option ("1-5", "6-15", "16-30") of an old snapshot. */
    static int legacyFrameCount(String rangeCode) {
        if (rangeCode == null) {
            return 2;
        }
        return switch (rangeCode.trim()) {
            case "6-15" -> 4;
            case "16-30" -> 6;
            default -> 3;
        };
    }

    private CommissionRequestEntity saveCommission(
            Long customerId,
            String title,
            String description,
            String targetMatrixDimensions,
            CommissionStatus status,
            Long assignedStaffId,
            Long assignedDesignerId,
            int revisionsUsed,
            ComputedBreakdown breakdown) {
        CommissionRequestEntity entity = CommissionRequestEntity.createPendingReview(
                customerId,
                title,
                description,
                breakdown.tierCode(),
                targetMatrixDimensions,
                breakdown.json(),
                breakdown.totalPrice(),
                breakdown.maxRevisions(),
                assignedStaffId
        );
        entity.setStatus(status);
        entity.setAssignedDesignerId(assignedDesignerId);
        entity.setRevisionsUsed(revisionsUsed);
        return commissionRequestRepository.saveAndFlush(entity);
    }

    private void attachReferences(Long commissionId, List<AttachmentSeed> attachments) {
        for (int i = 0; i < attachments.size(); i++) {
            AttachmentSeed seed = attachments.get(i);
            attachmentRepository.save(CommissionAttachmentEntity.create(commissionId, seed.imageUrl(), seed.caption(), i));
        }
    }

    private CommissionSubmissionEntity saveSubmission(
            Long commissionId,
            Long designerId,
            int versionNumber,
            String imageUrl,
            String designerNote,
            CommissionSubmissionStatus status,
            Long reviewerStaffId,
            String staffReviewNote,
            Instant reviewedAt,
            Instant deliveredAt,
            Instant submittedAt) {
        CommissionSubmissionEntity submission = CommissionSubmissionEntity.createDraft(
                commissionId, designerId, versionNumber, imageUrl, designerNote
        );
        submission.setStatus(status);
        submission.setReviewerStaffId(reviewerStaffId);
        submission.setStaffReviewNote(staffReviewNote);
        submission.setReviewedAt(reviewedAt);
        submission.setDeliveredAt(deliveredAt);
        CommissionSubmissionEntity saved = submissionRepository.saveAndFlush(submission);
        submissionRepository.updateCreatedAtForSeed(saved.getSubmissionId(), submittedAt);
        return saved;
    }

    private void addSystemUnlockMessage(CommissionRequestEntity commission, Instant paidAt) {
        saveMessage(CommissionMessageEntity.createSystemMessage(
                commission.getCommissionId(),
                CommissionPaymentMessages.paymentConfirmed(commission.getInitialPrice())
        ), paidAt);
    }

    private void saveMessage(CommissionMessageEntity message, Instant sentAt) {
        messageRepository.saveAndFlush(message);
        messageRepository.updateCreatedAtForSeed(message.getMessageId(), sentAt);
    }

    private void addChatMessage(
            Long commissionId,
            Long senderId,
            CommissionMessageSenderRole senderRole,
            CommissionMessageType messageType,
            String content,
            String mediaUrl,
            String metadataJson,
            Instant sentAt) {
        saveMessage(CommissionMessageEntity.create(
                commissionId, senderId, senderRole, messageType, content, mediaUrl, metadataJson
        ), sentAt);
    }

    private String deliverableMetadataJson(CommissionSubmissionEntity submission) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "submissionId", submission.getSubmissionId(),
                    "versionNumber", submission.getVersionNumber(),
                    "imageUrl", submission.getImageUrl()
            ));
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize deliverable card metadata [submissionId={}]", submission.getSubmissionId(), ex);
            return "{}";
        }
    }

    private CustomerProfileSnapshot resolveCustomer() {
        if (customerEmail != null && !customerEmail.isBlank()) {
            CustomerProfileSnapshot byEmail = customerLookupService.findProfileByEmail(customerEmail.trim()).orElse(null);
            if (byEmail != null) {
                return byEmail;
            }
        }
        return customerLookupService.findFirstProfile().orElse(null);
    }

    private Long resolveStaffEmployeeId() {
        List<Long> staffIds = employeeLookupService.findActiveStaffEmployeeIds();
        if (staffIds == null || staffIds.isEmpty()) {
            return null;
        }
        if (staffEmail != null && !staffEmail.isBlank()) {
            Map<Long, EmployeeProfileSnapshot> profiles = employeeLookupService.findProfilesByEmployeeIds(staffIds);
            if (profiles != null) {
                for (Long id : staffIds) {
                    EmployeeProfileSnapshot profile = profiles.get(id);
                    if (profile != null && profile.email() != null && profile.email().equalsIgnoreCase(staffEmail.trim())) {
                        return id;
                    }
                }
            }
        }
        return staffIds.get(0);
    }

    private List<Long> resolveDesignerEmployeeIds() {
        List<EmployeeProfileSnapshot> designers = employeeLookupService.findActiveDesigners();
        if (designers == null || designers.isEmpty()) {
            return List.of();
        }
        List<String> preferredEmails = new ArrayList<>();
        if (designerEmail != null && !designerEmail.isBlank()) {
            preferredEmails.add(designerEmail.trim());
        }
        preferredEmails.add(SEED_DESIGNER_2_EMAIL);
        preferredEmails.add(SEED_DESIGNER_3_EMAIL);
        preferredEmails.add(SEED_DESIGNER_4_EMAIL);

        LinkedHashSet<Long> orderedIds = new LinkedHashSet<>();
        for (String email : preferredEmails) {
            for (EmployeeProfileSnapshot profile : designers) {
                if (profile != null && profile.employeeId() != null && profile.email() != null
                        && profile.email().equalsIgnoreCase(email)) {
                    orderedIds.add(profile.employeeId());
                }
            }
        }
        designers.stream()
                .filter(Objects::nonNull)
                .filter(p -> p.employeeId() != null)
                .sorted(Comparator.comparingLong(EmployeeProfileSnapshot::employeeId))
                .map(EmployeeProfileSnapshot::employeeId)
                .forEach(orderedIds::add);
        return List.copyOf(orderedIds);
    }

    private static Long nextDesignerId(List<Long> designerEmployeeIds, AtomicInteger cursor) {
        if (designerEmployeeIds == null || designerEmployeeIds.isEmpty()) {
            return null;
        }
        int idx = Math.floorMod(cursor.getAndIncrement(), designerEmployeeIds.size());
        return designerEmployeeIds.get(idx);
    }

    private static CommissionPriceOptionEntity findOption(CommissionPriceConfigEntity config, String optionCode) {
        if (config == null || config.getOptions() == null || optionCode == null) {
            return null;
        }
        return config.getOptions().stream()
                .filter(Objects::nonNull)
                .filter(CommissionPriceOptionEntity::isActive)
                .filter(opt -> optionCode.equalsIgnoreCase(opt.getOptionCode()))
                .findFirst()
                .orElse(null);
    }

    private final class PricingContext {
        private final CommissionPricingTierEntity tier;
        private final Map<String, CommissionPriceConfigEntity> configsByKey;

        private PricingContext(CommissionPricingTierEntity tier, Map<String, CommissionPriceConfigEntity> configsByKey) {
            this.tier = tier;
            this.configsByKey = configsByKey;
        }

        private SelectionSeed single(String ruleKey, String optionCode) {
            CommissionPriceConfigEntity config = configsByKey.get(ruleKey.toUpperCase(Locale.ROOT));
            CommissionPriceOptionEntity option = findOption(config, optionCode);
            return new SelectionSeed(config, option != null ? List.of(option) : List.of(), 1, null);
        }

        private SelectionSeed multi(String ruleKey, List<String> optionCodes) {
            CommissionPriceConfigEntity config = configsByKey.get(ruleKey.toUpperCase(Locale.ROOT));
            List<CommissionPriceOptionEntity> selected = new ArrayList<>();
            for (String code : optionCodes) {
                CommissionPriceOptionEntity opt = findOption(config, code);
                if (opt != null) {
                    selected.add(opt);
                }
            }
            // Nothing picked from a multi-select rule: leave the rule out of the breakdown, as a real submit does.
            return selected.isEmpty() ? null : new SelectionSeed(config, selected, 1, null);
        }

        private SelectionSeed quantity(String ruleKey, int quantity) {
            CommissionPriceConfigEntity config = configsByKey.get(ruleKey.toUpperCase(Locale.ROOT));
            List<CommissionPriceOptionEntity> unitOptions = config == null || config.getOptions() == null
                    ? List.of()
                    : config.getOptions().stream()
                            .filter(Objects::nonNull)
                            .filter(CommissionPriceOptionEntity::isActive)
                            .limit(1)
                            .toList();
            return new SelectionSeed(config, unitOptions, quantity, null);
        }

        private SelectionSeed text(String ruleKey, String textValue) {
            CommissionPriceConfigEntity config = configsByKey.get(ruleKey.toUpperCase(Locale.ROOT));
            return new SelectionSeed(config, List.of(), 1, textValue);
        }

        private ComputedBreakdown buildBreakdown(SelectionSeed... seeds) {
            List<SelectionSeed> validSeeds = new ArrayList<>();
            List<ModifierLineInput> chargeLines = new ArrayList<>();
            Map<LineKey, Integer> indexByKey = new HashMap<>();

            for (SelectionSeed seed : seeds) {
                if (seed == null || seed.config() == null) {
                    continue;
                }
                validSeeds.add(seed);
                for (CommissionPriceOptionEntity opt : seed.options()) {
                    indexByKey.put(new LineKey(seed.config().getConfigId(), opt.getOptionId()), chargeLines.size());
                    chargeLines.add(new ModifierLineInput(seed.config(), opt, seed.quantity()));
                }
            }

            BigDecimal tierBase = tier.getBasePrice() != null ? tier.getBasePrice() : BigDecimal.ZERO;
            ModifierCalculationResult calc = invariantValidator.calculateModifierPipeline(tierBase, chargeLines);

            List<RuleSelectionSnapshot> ruleSnapshots = new ArrayList<>();
            for (SelectionSeed seed : validSeeds) {
                CommissionPriceConfigEntity config = seed.config();
                List<OptionSnapshot> optionSnapshots = new ArrayList<>();
                BigDecimal ruleTotal = BigDecimal.ZERO;

                for (CommissionPriceOptionEntity opt : seed.options()) {
                    Integer idx = indexByKey.get(new LineKey(config.getConfigId(), opt.getOptionId()));
                    BigDecimal amount = (idx != null && idx < calc.lineAmounts().size())
                            ? calc.lineAmounts().get(idx)
                            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                    ruleTotal = ruleTotal.add(amount);
                    optionSnapshots.add(new OptionSnapshot(
                            opt.getOptionId(),
                            opt.getOptionCode(),
                            opt.getOptionLabel(),
                            opt.resolvedModifierType(),
                            opt.getBasePrice() != null ? opt.getBasePrice() : BigDecimal.ZERO,
                            false,
                            amount
                    ));
                }

                ruleSnapshots.add(new RuleSelectionSnapshot(
                        config.getConfigId(),
                        config.getRuleKey(),
                        config.getName(),
                        config.getSelectionType(),
                        config.isBasePrice(),
                        config.getSelectionType() == SelectionType.QUANTITY ? seed.quantity() : null,
                        seed.textValue(),
                        optionSnapshots,
                        ruleTotal.setScale(2, RoundingMode.HALF_UP)
                ));
            }

            CommissionPriceBreakdownSnapshot snapshot = new CommissionPriceBreakdownSnapshot(
                    tier.getTierCode(),
                    tier.getName(),
                    tier.isCustom(),
                    tierBase.setScale(2, RoundingMode.HALF_UP),
                    tier.getDiscountPercent(),
                    tier.getMaxRevisions(),
                    ruleSnapshots,
                    calc.baseBucketTotal(),
                    calc.finalTotal(),
                    calc.finalTotal()
            );

            String json;
            try {
                json = objectMapper.writeValueAsString(snapshot);
            } catch (JsonProcessingException ex) {
                log.warn("Failed to serialize seeded price breakdown snapshot", ex);
                json = "{}";
            }
            return new ComputedBreakdown(tier.getTierCode(), tier.getMaxRevisions(), calc.finalTotal(), json);
        }
    }

    private record SelectionSeed(
            CommissionPriceConfigEntity config,
            List<CommissionPriceOptionEntity> options,
            int quantity,
            String textValue
    ) {}

    private record LineKey(Long configId, Long optionId) {}

    private record ComputedBreakdown(
            String tierCode,
            int maxRevisions,
            BigDecimal totalPrice,
            String json
    ) {}

    private record AttachmentSeed(String imageUrl, String caption) {}

    private record DecemberCommissionSpec(
            String title,
            String description,
            String matrixSize,
            boolean animated,
            int frameCount,
            List<String> addons,
            boolean waitsForAutoComplete,
            boolean drawnLate,
            int revisionRounds,
            String submissionImageUrl
    ) {}

    /** When each step of a daily commission happened, or will happen. */
    private record DailyTimeline(
            Instant createdAt,
            Instant paidAt,
            Instant assignedAt,
            Instant submittedAt,
            Instant deliveredAt,
            Instant completedAt,
            int revisionRounds,
            CommissionStatus status
    ) {
        private static final Duration DRAWING = Duration.ofHours(40);
        private static final Duration LATE_DRAWING = CommissionDeadlinePolicy.DRAWING_WINDOW.plusHours(5);
        private static final Duration REVIEW = Duration.ofHours(8);
        /** From one delivered version to the next: the customer's feedback, the estimate and the redraw. */
        private static final Duration REVISION_ROUND = Duration.ofHours(48);
        private static final Duration ACCEPTANCE = Duration.ofHours(20);

        private static DailyTimeline of(Instant dayStart, DecemberCommissionSpec spec, Instant now) {
            Instant createdAt = dayStart.plus(Duration.ofMinutes(11 * 60 + 30));
            if (createdAt.isAfter(now)) {
                // Today, before 11:30: halfway through the part of the day that has passed
                createdAt = dayStart.plus(Duration.between(dayStart, now).dividedBy(2));
            }
            Instant paidAt = createdAt.plus(2, ChronoUnit.HOURS);
            Instant assignedAt = createdAt.plus(3, ChronoUnit.HOURS);
            Instant submittedAt = assignedAt.plus(spec.drawnLate() ? LATE_DRAWING : DRAWING);
            Instant firstDeliveredAt = submittedAt.plus(REVIEW);

            // Revisions are only told as finished ones: until then the commission counts as not revised yet.
            Instant lastDeliveredAt = firstDeliveredAt.plus(REVISION_ROUND.multipliedBy(spec.revisionRounds()));
            boolean revised = !lastDeliveredAt.plus(ACCEPTANCE).isAfter(now);
            int rounds = revised ? spec.revisionRounds() : 0;
            Instant deliveredAt = revised ? lastDeliveredAt : firstDeliveredAt;
            boolean waits = spec.waitsForAutoComplete() || rounds < spec.revisionRounds();
            Instant completedAt = deliveredAt.plus(
                    waits ? PostDeliverableCardUseCase.AUTO_COMPLETE_WINDOW : ACCEPTANCE);

            CommissionStatus status;
            if (now.isBefore(assignedAt)) {
                status = CommissionStatus.PAID;
            } else if (now.isBefore(submittedAt)) {
                status = CommissionStatus.IN_PROGRESS;
            } else if (now.isBefore(deliveredAt)) {
                status = CommissionStatus.INTERNAL_REVIEW;
            } else if (now.isBefore(completedAt)) {
                status = CommissionStatus.PREVIEW_DELIVERED;
            } else {
                status = CommissionStatus.COMPLETED;
            }
            return new DailyTimeline(createdAt, paidAt.isAfter(now) ? now : paidAt, assignedAt, submittedAt,
                    deliveredAt, completedAt, rounds, status);
        }

        private Instant lastEventAt(Instant now) {
            return switch (status) {
                case PAID -> paidAt;
                case IN_PROGRESS -> assignedAt;
                case INTERNAL_REVIEW -> submittedAt;
                case PREVIEW_DELIVERED -> deliveredAt;
                case COMPLETED -> completedAt;
                default -> now;
            };
        }
    }
}
