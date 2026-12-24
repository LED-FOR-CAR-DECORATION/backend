package com.lumintra.backend.device.infrastructure.bootstrap;

import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.domain.model.LedInstanceStatus;
import com.lumintra.backend.device.domain.model.LedModelStatus;
import com.lumintra.backend.device.domain.service.FirmwareBinaryStorage;
import com.lumintra.backend.device.domain.service.OrderFulfillmentLookupService;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedInstanceRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Seeds representative physical {@link LedInstanceEntity} warehouse, transit, bound, returned,
 * and decommissioned records after {@code IamDataSeeder}, {@code StoreDataSeeder}, and {@code CommerceDataSeeder} run.
 */
@Component
@Order(4)
@RequiredArgsConstructor
public class DeviceDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DeviceDataSeeder.class);

    public static final int DEFAULT_IN_STOCK_PER_MODEL = 10;

    /**
     * Factory firmware recorded for each seeded LED model. Kept below 1.0.0 because uploads must be higher than
     * every existing version, and the first real release is uploaded as 1.0.0.
     */
    public static final String SEED_FIRMWARE_VERSION = "0.9.0";
    /** Real 64x32 panels ship with the 1.0.0 "before" image (see scripts/ota-demo). */
    public static final String SEED_FIRMWARE_VERSION_64X32 = "1.0.0";
    private static final String SEED_FIRMWARE_CHANGELOG = "Firmware xuất xưởng (dữ liệu mẫu, không có tệp cài đặt).";
    /** SHA-256 of an empty file: the seeded release has no binary. */
    private static final String EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    public static final String SEED_SERIAL_IN_STOCK_1 = "LMT-64X64-SEED-0001";
    public static final String SEED_SERIAL_IN_STOCK_2 = "LMT-64X64-SEED-0002";
    public static final String SEED_SERIAL_DEMO_IN_STOCK = "LMT-64X32-SEED-0003";
    public static final String SEED_SERIAL_IN_TRANSIT = "LMT-64X32-SEED-0014";
    public static final String SEED_SERIAL_BOUND = "LMT-64X64-SEED-0004";
    public static final String SEED_SERIAL_RETURNED = "LMT-64X64-SEED-0005";
    public static final String SEED_SERIAL_DECOMMISSIONED = "LMT-64X64-SEED-0006";
    public static final String SEED_SERIAL_WARRANTY_CLEAN = "LMT-64X64-SEED-0007";
    public static final String SEED_SERIAL_WARRANTY_EXPIRED = "LMT-64X32-SEED-0008";
    public static final String SEED_SERIAL_CUST2_PENDING = "LMT-64X64-SEED-0009";
    public static final String SEED_SERIAL_CUST2_APPROVED = "LMT-64X32-SEED-0010";
    public static final String SEED_SERIAL_CUST3_COMPLETED = "LMT-64X64-SEED-0011";
    public static final String SEED_SERIAL_CUST4_REJECTED = "LMT-64X32-SEED-0012";
    public static final String SEED_SERIAL_CUST4_PENDING = "LMT-64X64-SEED-0013";

    /** On its way to the customer with the SHIPPING order. */
    public static final String SEED_SERIAL_SHIPPING = "LMT-64X64-SEED-0015";
    /** Second unit of customer 3's order for two LEDs. */
    public static final String SEED_SERIAL_CUST3_SECOND = "LMT-64X64-SEED-0016";

    private static final String SEED_ORDER_SHIPPING_SUFFIX = "SEED0004";
    private static final String SEED_ORDER_DELIVERED_SUFFIX = "SEED0005";
    private static final String SEED_ORDER_DELIVERY_FAILED_SUFFIX = "SEED0006";
    private static final String SEED_ORDER_COMPLETED_SUFFIX = "SEED0007";
    private static final String SEED_ORDER_WARRANTY_CLEAN_SUFFIX = "SEED0012";
    private static final String SEED_ORDER_WARRANTY_EXPIRED_SUFFIX = "SEED0013";
    private static final String SEED_ORDER_CUST2_PENDING_SUFFIX = "SEED0014";
    private static final String SEED_ORDER_CUST2_APPROVED_SUFFIX = "SEED0015";
    private static final String SEED_ORDER_CUST3_COMPLETED_SUFFIX = "SEED0016";
    private static final String SEED_ORDER_CUST4_REJECTED_SUFFIX = "SEED0017";
    private static final String SEED_ORDER_CUST4_PENDING_SUFFIX = "SEED0018";

    private static final String SEED_CUSTOMER_2_EMAIL = "minhanh.nguyen@gmail.com";
    private static final String SEED_CUSTOMER_3_EMAIL = "quocbao.tran@gmail.com";
    private static final String SEED_CUSTOMER_4_EMAIL = "thaovy.le@gmail.com";

    private static final Set<String> LEGACY_CUSTOM_DEVICE_NAMES = Set.of(
            "Civic - Đèn kính sau LED",
            "Wave Alpha - Bảng LED mini",
            "Mazda 3 - Đèn kính sau",
            "Bàn làm việc Gaming RGB",
            "Quầy thu ngân Cafe Lumintra",
            "SH 150i - Biển LED sau xe",
            "VF e34 - Bảng LED chào mừng",
            "Lumintra Matrix 64x64 Pro",
            "Lumintra Matrix 64x32 Compact",
            "Lumintra Matrix 32x16 Mini",
            "Lumintra Matrix 32x64"
    );

    private final LedModelRepository ledModelRepository;
    private final LedInstanceRepository ledInstanceRepository;
    private final FirmwareVersionRepository firmwareVersionRepository;
    private final CustomerLookupService customerLookupService;
    private final OrderFulfillmentLookupService orderFulfillmentLookupService;

    @Value("${app.seed.test-customer-email:}")
    private String customerEmail;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        log.info("Checking database for base LED instance seed data...");

        List<LedModelEntity> models = ledModelRepository.findAll(Sort.by(Sort.Direction.ASC, "modelId"));
        if (models.isEmpty()) {
            log.warn("No LED hardware models found in database. Skipping LED instance seed data.");
            return;
        }

        LedModelEntity primaryModel = resolveLedModel(models, 64, 64, "64x64", null);
        LedModelEntity secondaryModel = resolveLedModel(models, 64, 32, "64x32", primaryModel);
        CustomerProfileSnapshot customer = resolveCustomer();

        Instant now = Instant.now();
        Instant manufacturedAt = now.minus(30, ChronoUnit.DAYS);

        // Released before the oldest seeded unit was made, as every unit leaves the factory with it.
        Map<Long, Long> firmwareIdByModel = seedModelFirmware(models, now.minus(240, ChronoUnit.DAYS));

        int seededCount = 0;

        seededCount += seedIfAbsent(LedInstanceEntity.createInStock(
                primaryModel.getModelId(),
                SEED_SERIAL_IN_STOCK_1,
                "AA:BB:CC:11:22:01",
                manufacturedAt
        ), null, firmwareIdByModel);
        seededCount += seedIfAbsent(LedInstanceEntity.createInStock(
                primaryModel.getModelId(),
                SEED_SERIAL_IN_STOCK_2,
                "AA:BB:CC:11:22:02",
                manufacturedAt.plus(2, ChronoUnit.DAYS)
        ), null, firmwareIdByModel);
        seededCount += seedIfAbsent(LedInstanceEntity.createInStock(
                secondaryModel.getModelId(),
                SEED_SERIAL_DEMO_IN_STOCK,
                "24:D7:EB:18:24:0E",
                manufacturedAt
        ), null, firmwareIdByModel);
        seededCount += seedIfAbsent(LedInstanceEntity.createWithState(
                secondaryModel.getModelId(),
                SEED_SERIAL_IN_TRANSIT,
                "AA:BB:CC:11:22:14",
                null,
                null,
                LedInstanceStatus.IN_TRANSIT,
                manufacturedAt,
                null,
                null
        ), SEED_ORDER_DELIVERED_SUFFIX, firmwareIdByModel);

        if (customer != null) {
            // Bound on the day its order (SEED0007) was delivered
            Instant boundAt = now.minus(2, ChronoUnit.DAYS);
            Instant warrantyExpiresAt = boundAt.plus(180, ChronoUnit.DAYS);
            seededCount += seedIfAbsent(LedInstanceEntity.createWithState(
                    primaryModel.getModelId(),
                    SEED_SERIAL_BOUND,
                    "AA:BB:CC:11:22:04",
                    customer.customerId(),
                    primaryModel.getModelName(),
                    LedInstanceStatus.BOUND,
                    manufacturedAt,
                    boundAt,
                    warrantyExpiresAt
            ), SEED_ORDER_COMPLETED_SUFFIX, firmwareIdByModel);
        }

        seededCount += seedIfAbsent(LedInstanceEntity.createWithState(
                primaryModel.getModelId(),
                SEED_SERIAL_RETURNED,
                "AA:BB:CC:11:22:05",
                null,
                null,
                LedInstanceStatus.RETURNED,
                manufacturedAt,
                null,
                null
        ), SEED_ORDER_DELIVERY_FAILED_SUFFIX, firmwareIdByModel);
        seededCount += seedIfAbsent(LedInstanceEntity.createWithState(
                primaryModel.getModelId(),
                SEED_SERIAL_DECOMMISSIONED,
                "AA:BB:CC:11:22:06",
                null,
                null,
                LedInstanceStatus.DECOMMISSIONED,
                manufacturedAt,
                null,
                null
        ), null, firmwareIdByModel);

        seededCount += seedWarrantyBoundDevices(
                primaryModel, secondaryModel, customer, now, firmwareIdByModel);
        seededCount += seedIfAbsent(LedInstanceEntity.createWithState(
                primaryModel.getModelId(),
                SEED_SERIAL_SHIPPING,
                "AA:BB:CC:11:22:15",
                null,
                null,
                LedInstanceStatus.IN_TRANSIT,
                manufacturedAt,
                null,
                null
        ), SEED_ORDER_SHIPPING_SUFFIX, firmwareIdByModel);
        seededCount += seedModelWarehouseStockInstances(models, manufacturedAt, firmwareIdByModel);
        syncModelStocksWithInStockInstances(models);

        log.info("LED instance seed verification complete [seededCount={}]", seededCount);
    }

    /**
     * Gives every LED model without any firmware release an ACTIVE factory version. Models that already have
     * releases are left alone, so uploaded firmware always wins.
     *
     * @return modelId to the ACTIVE firmware id, recorded as the installed version of newly seeded devices
     */
    private Map<Long, Long> seedModelFirmware(List<LedModelEntity> models, Instant releasedAt) {
        Map<Long, Long> activeByModel = new HashMap<>();
        for (LedModelEntity model : models) {
            Long modelId = model.getModelId();
            if (modelId == null) {
                continue;
            }
            List<FirmwareVersionEntity> releases = firmwareVersionRepository.findByModelId(modelId);
            if (!releases.isEmpty()) {
                releases.stream()
                        .filter(release -> release.getStatus() == FirmwareStatus.ACTIVE)
                        .findFirst()
                        .ifPresent(release -> activeByModel.put(modelId, release.getFirmwareId()));
                continue;
            }
            String version = "64X32".equals(resolveDimensionTag(model, 0))
                    ? SEED_FIRMWARE_VERSION_64X32 : SEED_FIRMWARE_VERSION;
            FirmwareVersionEntity saved = firmwareVersionRepository.save(FirmwareVersionEntity.create(
                    modelId, version, SEED_FIRMWARE_CHANGELOG,
                    FirmwareBinaryStorage.objectKey(modelId, version), 0L, EMPTY_SHA256,
                    FirmwareStatus.ACTIVE, null, releasedAt));
            activeByModel.put(modelId, saved.getFirmwareId());
            log.info("Seeded factory firmware [firmwareId={}] [modelId={}] [version={}]",
                    saved.getFirmwareId(), modelId, version);
        }
        return activeByModel;
    }

    /**
     * Ensures each seeded LED model has {@link #DEFAULT_IN_STOCK_PER_MODEL} physical IN_STOCK instances
     * so warehouse stock quantities align 1:1 with tracked hardware serial units.
     */
    private int seedModelWarehouseStockInstances(
            List<LedModelEntity> models, Instant manufacturedAt, Map<Long, Long> firmwareIdByModel) {
        int seeded = 0;
        for (int modelIdx = 0; modelIdx < models.size(); modelIdx++) {
            LedModelEntity model = models.get(modelIdx);
            if (model.getModelId() == null || model.getStatus() == LedModelStatus.DEPRECATED) {
                continue;
            }
            String dimTag = resolveDimensionTag(model, modelIdx);
            // Primary model already seeds 2 IN_STOCK (SEED-0001, SEED-0002); secondary model seeds 1 IN_STOCK (SEED-0003).
            int startSeq = modelIdx == 0 ? 3 : (modelIdx == 1 ? 2 : 1);
            int macGroup = 0x21 + modelIdx;
            for (int seq = startSeq; seq <= DEFAULT_IN_STOCK_PER_MODEL; seq++) {
                String serial = String.format(Locale.ROOT, "LMT-%s-M%d-%04d", dimTag, model.getModelId(), seq);
                String mac = String.format(Locale.ROOT, "AA:BB:CC:%02X:00:%02X", macGroup, seq);
                seeded += seedIfAbsent(LedInstanceEntity.createInStock(
                        model.getModelId(),
                        serial,
                        mac,
                        manufacturedAt.plus(seq, ChronoUnit.DAYS)
                ), null, firmwareIdByModel);
            }
        }
        return seeded;
    }

    private void syncModelStocksWithInStockInstances(List<LedModelEntity> models) {
        for (LedModelEntity model : models) {
            if (model.getModelId() == null || model.getStatus() == LedModelStatus.DEPRECATED) {
                continue;
            }
            long inStockCount = ledInstanceRepository.countByModelIdAndStatus(
                    model.getModelId(), LedInstanceStatus.IN_STOCK);
            if (!Objects.equals(model.getStockQuantity(), inStockCount)) {
                model.setStockQuantity(inStockCount);
                model.setStatus(inStockCount > 0L ? LedModelStatus.ACTIVE : LedModelStatus.OUT_OF_STOCK);
                ledModelRepository.save(model);
                log.info("Synced LED model stockQuantity with IN_STOCK instances [modelId={}] [stockQuantity={}]",
                        model.getModelId(), inStockCount);
            }
        }
    }

    private LedModelEntity resolveLedModel(
            List<LedModelEntity> models,
            int targetWidth,
            int targetHeight,
            String resolutionToken,
            LedModelEntity excluded) {
        return models.stream()
                .filter(m -> isDistinctModel(m, excluded))
                .filter(m -> Objects.equals(m.getWidthPx(), targetWidth) && Objects.equals(m.getHeightPx(), targetHeight))
                .findFirst()
                .or(() -> models.stream()
                        .filter(m -> isDistinctModel(m, excluded))
                        .filter(m -> m.getModelName() != null
                                && m.getModelName().toLowerCase(Locale.ROOT).contains(resolutionToken))
                        .findFirst())
                .or(() -> models.stream()
                        .filter(m -> isDistinctModel(m, excluded))
                        .findFirst())
                .orElse(models.get(0));
    }

    private boolean isDistinctModel(LedModelEntity candidate, LedModelEntity excluded) {
        if (excluded == null) {
            return true;
        }
        if (candidate == excluded) {
            return false;
        }
        return excluded.getModelId() == null || !Objects.equals(candidate.getModelId(), excluded.getModelId());
    }

    private String resolveDimensionTag(LedModelEntity model, int modelIdx) {
        if (model.getWidthPx() != null && model.getHeightPx() != null) {
            return model.getWidthPx() + "X" + model.getHeightPx();
        }
        return "M" + (modelIdx + 1);
    }

    private int seedWarrantyBoundDevices(
            LedModelEntity primaryModel,
            LedModelEntity secondaryModel,
            CustomerProfileSnapshot primaryCustomer,
            Instant now,
            Map<Long, Long> firmwareIdByModel) {
        int seeded = 0;

        if (primaryCustomer != null) {
            seeded += seedBoundDevice(
                    primaryModel.getModelId(),
                    SEED_SERIAL_WARRANTY_CLEAN,
                    "AA:BB:CC:11:22:07",
                    primaryCustomer.customerId(),
                    primaryModel.getModelName(),
                    now.minus(35, ChronoUnit.DAYS),
                    now.minus(10, ChronoUnit.DAYS),
                    SEED_ORDER_WARRANTY_CLEAN_SUFFIX,
                    firmwareIdByModel
            );
            seeded += seedBoundDevice(
                    secondaryModel.getModelId(),
                    SEED_SERIAL_WARRANTY_EXPIRED,
                    "AA:BB:CC:11:22:08",
                    primaryCustomer.customerId(),
                    secondaryModel.getModelName(),
                    now.minus(230, ChronoUnit.DAYS),
                    now.minus(200, ChronoUnit.DAYS),
                    SEED_ORDER_WARRANTY_EXPIRED_SUFFIX,
                    firmwareIdByModel
            );
        }

        CustomerProfileSnapshot customer2 = customerLookupService.findProfileByEmail(SEED_CUSTOMER_2_EMAIL).orElse(null);
        if (customer2 != null) {
            seeded += seedBoundDevice(
                    primaryModel.getModelId(),
                    SEED_SERIAL_CUST2_PENDING,
                    "AA:BB:CC:11:22:09",
                    customer2.customerId(),
                    primaryModel.getModelName(),
                    now.minus(40, ChronoUnit.DAYS),
                    now.minus(15, ChronoUnit.DAYS),
                    SEED_ORDER_CUST2_PENDING_SUFFIX,
                    firmwareIdByModel
            );
            seeded += seedBoundDevice(
                    secondaryModel.getModelId(),
                    SEED_SERIAL_CUST2_APPROVED,
                    "AA:BB:CC:11:22:10",
                    customer2.customerId(),
                    secondaryModel.getModelName(),
                    now.minus(50, ChronoUnit.DAYS),
                    now.minus(25, ChronoUnit.DAYS),
                    SEED_ORDER_CUST2_APPROVED_SUFFIX,
                    firmwareIdByModel
            );
        }

        CustomerProfileSnapshot customer3 = customerLookupService.findProfileByEmail(SEED_CUSTOMER_3_EMAIL).orElse(null);
        if (customer3 != null) {
            seeded += seedBoundDevice(
                    primaryModel.getModelId(),
                    SEED_SERIAL_CUST3_COMPLETED,
                    "AA:BB:CC:11:22:11",
                    customer3.customerId(),
                    primaryModel.getModelName(),
                    now.minus(65, ChronoUnit.DAYS),
                    now.minus(40, ChronoUnit.DAYS),
                    SEED_ORDER_CUST3_COMPLETED_SUFFIX,
                    firmwareIdByModel
            );
            seeded += seedBoundDevice(
                    primaryModel.getModelId(),
                    SEED_SERIAL_CUST3_SECOND,
                    "AA:BB:CC:11:22:16",
                    customer3.customerId(),
                    primaryModel.getModelName(),
                    now.minus(65, ChronoUnit.DAYS),
                    now.minus(40, ChronoUnit.DAYS),
                    SEED_ORDER_CUST3_COMPLETED_SUFFIX,
                    firmwareIdByModel
            );
        }

        CustomerProfileSnapshot customer4 = customerLookupService.findProfileByEmail(SEED_CUSTOMER_4_EMAIL).orElse(null);
        if (customer4 != null) {
            seeded += seedBoundDevice(
                    secondaryModel.getModelId(),
                    SEED_SERIAL_CUST4_REJECTED,
                    "AA:BB:CC:11:22:12",
                    customer4.customerId(),
                    secondaryModel.getModelName(),
                    now.minus(35, ChronoUnit.DAYS),
                    now.minus(12, ChronoUnit.DAYS),
                    SEED_ORDER_CUST4_REJECTED_SUFFIX,
                    firmwareIdByModel
            );
            seeded += seedBoundDevice(
                    primaryModel.getModelId(),
                    SEED_SERIAL_CUST4_PENDING,
                    "AA:BB:CC:11:22:13",
                    customer4.customerId(),
                    primaryModel.getModelName(),
                    now.minus(30, ChronoUnit.DAYS),
                    now.minus(7, ChronoUnit.DAYS),
                    SEED_ORDER_CUST4_PENDING_SUFFIX,
                    firmwareIdByModel
            );
        }

        return seeded;
    }

    private int seedBoundDevice(
            Long modelId,
            String serialNumber,
            String macAddress,
            Long customerId,
            String deviceName,
            Instant manufacturedAt,
            Instant boundAt,
            String orderSuffix,
            Map<Long, Long> firmwareIdByModel) {
        return seedIfAbsent(LedInstanceEntity.createWithState(
                modelId,
                serialNumber,
                macAddress,
                customerId,
                deviceName,
                LedInstanceStatus.BOUND,
                manufacturedAt,
                boundAt,
                boundAt.plus(180, ChronoUnit.DAYS)
        ), orderSuffix, firmwareIdByModel);
    }

    private CustomerProfileSnapshot resolveCustomer() {
        if (customerEmail != null && !customerEmail.isBlank()) {
            return customerLookupService.findProfileByEmail(customerEmail.strip())
                    .or(customerLookupService::findFirstProfile)
                    .orElse(null);
        }
        return customerLookupService.findFirstProfile().orElse(null);
    }

    private int seedIfAbsent(
            LedInstanceEntity candidate, String orderTransactionSuffix, Map<Long, Long> firmwareIdByModel) {
        if (ledInstanceRepository.existsBySerialNumber(candidate.getSerialNumber())) {
            ledInstanceRepository.findBySerialNumber(candidate.getSerialNumber()).ifPresent(existing -> {
                if (candidate.getDeviceName() != null
                        && existing.getDeviceName() != null
                        && LEGACY_CUSTOM_DEVICE_NAMES.contains(existing.getDeviceName())) {
                    existing.setDeviceName(candidate.getDeviceName());
                    ledInstanceRepository.save(existing);
                }
                if (orderTransactionSuffix != null && orderFulfillmentLookupService != null) {
                    orderFulfillmentLookupService.seedOrderFulfillmentIfPresent(
                            orderTransactionSuffix, existing.getInstanceId());
                }
            });
            return 0;
        }
        candidate.setCurrentFirmwareId(firmwareIdByModel.get(candidate.getModelId()));
        LedInstanceEntity saved = ledInstanceRepository.save(candidate);
        if (orderTransactionSuffix != null && orderFulfillmentLookupService != null && saved.getInstanceId() != null) {
            orderFulfillmentLookupService.seedOrderFulfillmentIfPresent(
                    orderTransactionSuffix, saved.getInstanceId());
        }
        log.info("Seeded LED instance [instanceId={}] [modelId={}] [serialNumber={}] [status={}]",
                saved.getInstanceId(), saved.getModelId(), saved.getSerialNumber(), saved.getStatus());
        return 1;
    }
}
