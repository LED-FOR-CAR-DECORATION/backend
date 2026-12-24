package com.lumintra.backend.device;

import com.lumintra.backend.device.domain.model.LedInstanceStatus;
import com.lumintra.backend.device.infrastructure.bootstrap.DeviceDataSeeder;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedInstanceRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.iam.domain.model.CustomerProfileSnapshot;
import com.lumintra.backend.iam.domain.service.CustomerLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.ApplicationArguments;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DeviceDataSeederTest {

    @Mock
    private LedModelRepository ledModelRepository;

    @Mock
    private LedInstanceRepository ledInstanceRepository;

    @Mock
    private CustomerLookupService customerLookupService;

    @Mock
    private FirmwareVersionRepository firmwareVersionRepository;

    @BeforeEach
    void persistFirmware() {
        lenient().when(firmwareVersionRepository.save(any(FirmwareVersionEntity.class))).thenAnswer(inv -> {
            FirmwareVersionEntity saved = inv.getArgument(0);
            saved.setFirmwareId(900L + saved.getModelId());
            return saved;
        });
    }

    @Mock
    private com.lumintra.backend.device.domain.service.OrderFulfillmentLookupService orderFulfillmentLookupService;

    @Mock
    private ApplicationArguments applicationArguments;

    @InjectMocks
    private DeviceDataSeeder seeder;

    @Captor
    private ArgumentCaptor<LedInstanceEntity> instanceCaptor;

    @Test
    @DisplayName("DEV-173 SEED-01 [N]: Seeds 10 IN_STOCK instances per LED model plus lifecycle/warranty units and syncs stockQuantity")
    void run_cleanDatabaseWithModelsAndCustomer_seedsAllStatuses() {
        LedModelEntity pro = LedModelEntity.createForProduct(
                101L, "Tấm LED Lumintra 64x64 Cao Cấp", Map.of("resolution", "64x64"), 50L);
        LedModelEntity compact = LedModelEntity.createForProduct(
                102L, "Tấm LED Lumintra 64x32 Gọn Nhẹ", Map.of("resolution", "64x32"), 30L);

        given(ledModelRepository.findAll(any(Sort.class))).willReturn(List.of(pro, compact));
        given(customerLookupService.findFirstProfile()).willReturn(
                Optional.of(new CustomerProfileSnapshot(42L, "Nguyen Van A", "0901234567", "customer@example.com")));
        given(ledInstanceRepository.existsBySerialNumber(anyString())).willReturn(false);
        given(ledInstanceRepository.countByModelIdAndStatus(101L, LedInstanceStatus.IN_STOCK)).willReturn(10L);
        given(ledInstanceRepository.countByModelIdAndStatus(102L, LedInstanceStatus.IN_STOCK)).willReturn(10L);

        AtomicLong ids = new AtomicLong(1L);
        given(ledInstanceRepository.save(any(LedInstanceEntity.class))).willAnswer(inv -> {
            LedInstanceEntity saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "instanceId", ids.getAndIncrement());
            return saved;
        });

        seeder.run(applicationArguments);

        // 10 base + warranty instances for primary customer + 8 more IN_STOCK for pro + 9 more IN_STOCK for compact = 27
        verify(ledInstanceRepository, times(27)).save(instanceCaptor.capture());
        List<LedInstanceEntity> saved = instanceCaptor.getAllValues();

        LedInstanceEntity demoUnit = saved.stream()
                .filter(i -> DeviceDataSeeder.SEED_SERIAL_DEMO_IN_STOCK.equals(i.getSerialNumber()))
                .findFirst()
                .orElseThrow();
        assertThat(demoUnit.getStatus()).isEqualTo(LedInstanceStatus.IN_STOCK);
        assertThat(demoUnit.getMacAddress()).isEqualTo("24:D7:EB:18:24:0E");

        LedInstanceEntity inTransitUnit = saved.stream()
                .filter(i -> DeviceDataSeeder.SEED_SERIAL_IN_TRANSIT.equals(i.getSerialNumber()))
                .findFirst()
                .orElseThrow();
        assertThat(inTransitUnit.getStatus()).isEqualTo(LedInstanceStatus.IN_TRANSIT);

        long proInStock = saved.stream()
                .filter(i -> Long.valueOf(101L).equals(i.getModelId()) && i.getStatus() == LedInstanceStatus.IN_STOCK)
                .count();
        long compactInStock = saved.stream()
                .filter(i -> Long.valueOf(102L).equals(i.getModelId()) && i.getStatus() == LedInstanceStatus.IN_STOCK)
                .count();
        assertThat(proInStock).isEqualTo(10L);
        assertThat(compactInStock).isEqualTo(10L);

        assertThat(pro.getStockQuantity()).isEqualTo(10L);
        assertThat(compact.getStockQuantity()).isEqualTo(10L);
        verify(ledModelRepository, times(2)).save(any(LedModelEntity.class));

        LedInstanceEntity bound = saved.get(4);
        assertThat(bound.getOwnerCustomerId()).isEqualTo(42L);
        assertThat(bound.getBoundAt()).isNotNull();
        assertThat(bound.getWarrantyExpiresAt()).isAfter(bound.getBoundAt());

        LedInstanceEntity cleanWarranty = saved.get(7);
        assertThat(cleanWarranty.getSerialNumber()).isEqualTo(DeviceDataSeeder.SEED_SERIAL_WARRANTY_CLEAN);
        assertThat(cleanWarranty.getOwnerCustomerId()).isEqualTo(42L);
        assertThat(cleanWarranty.getWarrantyExpiresAt()).isAfter(java.time.Instant.now());

        LedInstanceEntity expiredWarranty = saved.get(8);
        assertThat(expiredWarranty.getSerialNumber()).isEqualTo(DeviceDataSeeder.SEED_SERIAL_WARRANTY_EXPIRED);
        assertThat(expiredWarranty.getOwnerCustomerId()).isEqualTo(42L);
        assertThat(expiredWarranty.getWarrantyExpiresAt()).isBefore(java.time.Instant.now());
    }

    @Test
    @DisplayName("N: Seeds 33 LED instances (10 IN_STOCK per model + 13 lifecycle/multi-customer warranty units) when extra customer profiles exist")
    void run_withExtraCustomerProfiles_seedsAll13Instances() {
        LedModelEntity pro = LedModelEntity.createForProduct(
                101L, "Tấm LED Lumintra 64x64 Cao Cấp", Map.of("resolution", "64x64"), 10L);
        LedModelEntity compact = LedModelEntity.createForProduct(
                102L, "Tấm LED Lumintra 64x32 Gọn Nhẹ", Map.of("resolution", "64x32"), 10L);

        given(ledModelRepository.findAll(any(Sort.class))).willReturn(List.of(pro, compact));
        given(customerLookupService.findFirstProfile()).willReturn(
                Optional.of(new CustomerProfileSnapshot(42L, "Nguyen Van A", "0901234567", "customer@example.com")));
        given(customerLookupService.findProfileByEmail("minhanh.nguyen@gmail.com")).willReturn(
                Optional.of(new CustomerProfileSnapshot(43L, "Nguyễn Minh Anh", "0902345678", "minhanh.nguyen@gmail.com")));
        given(customerLookupService.findProfileByEmail("quocbao.tran@gmail.com")).willReturn(
                Optional.of(new CustomerProfileSnapshot(44L, "Trần Quốc Bảo", "0903456789", "quocbao.tran@gmail.com")));
        given(customerLookupService.findProfileByEmail("thaovy.le@gmail.com")).willReturn(
                Optional.of(new CustomerProfileSnapshot(45L, "Lê Thảo Vy", "0904567890", "thaovy.le@gmail.com")));
        given(ledInstanceRepository.existsBySerialNumber(anyString())).willReturn(false);
        given(ledInstanceRepository.countByModelIdAndStatus(101L, LedInstanceStatus.IN_STOCK)).willReturn(10L);
        given(ledInstanceRepository.countByModelIdAndStatus(102L, LedInstanceStatus.IN_STOCK)).willReturn(10L);

        AtomicLong ids = new AtomicLong(1L);
        given(ledInstanceRepository.save(any(LedInstanceEntity.class))).willAnswer(inv -> {
            LedInstanceEntity saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "instanceId", ids.getAndIncrement());
            return saved;
        });

        seeder.run(applicationArguments);

        // 16 base + multi-customer warranty instances + 8 more IN_STOCK for pro + 9 more IN_STOCK for compact = 33
        verify(ledInstanceRepository, times(33)).save(instanceCaptor.capture());
        List<LedInstanceEntity> allSaved = instanceCaptor.getAllValues();
        assertThat(allSaved.stream()
                .filter(instance -> instance.getStatus() == LedInstanceStatus.BOUND)
                .map(LedInstanceEntity::getDeviceName))
                .allSatisfy(name -> assertThat(name).isIn(
                        "Tấm LED Lumintra 64x64 Cao Cấp",
                        "Tấm LED Lumintra 64x32 Gọn Nhẹ"));
        assertThat(allSaved)
                .filteredOn(i -> i.getSerialNumber().startsWith("LMT-64X64-SEED-"))
                .allSatisfy(i -> assertThat(i.getModelId()).isEqualTo(101L));
        assertThat(allSaved)
                .filteredOn(i -> i.getSerialNumber().startsWith("LMT-64X32-SEED-"))
                .allSatisfy(i -> assertThat(i.getModelId()).isEqualTo(102L));
    }

    @Test
    @DisplayName("DEV-173 SEED-02 [B]: Skips seeding safely when no LED models exist or when records already exist")
    void run_missingModelsOrExistingInstances_handlesIdempotently() {
        given(ledModelRepository.findAll(any(Sort.class))).willReturn(List.of());

        seeder.run(applicationArguments);

        verifyNoInteractions(ledInstanceRepository);

        LedModelEntity pro = LedModelEntity.createForProduct(101L, "Matrix 64x64 Pro", Map.of(), 10L);
        given(ledModelRepository.findAll(any(Sort.class))).willReturn(List.of(pro));
        given(customerLookupService.findFirstProfile()).willReturn(Optional.empty());
        given(ledInstanceRepository.existsBySerialNumber(anyString())).willReturn(true);
        given(ledInstanceRepository.countByModelIdAndStatus(101L, LedInstanceStatus.IN_STOCK)).willReturn(10L);

        seeder.run(applicationArguments);

        verify(ledInstanceRepository, never()).save(any());
    }

    @Test
    @DisplayName("N: Every LED model gets an ACTIVE factory firmware and its new devices are recorded on it")
    void run_modelsWithoutFirmware_seedsFactoryFirmware() {
        LedModelEntity pro = LedModelEntity.createForProduct(101L, "Matrix 64x64", Map.of("resolution", "64x64"), 10L);
        LedModelEntity compact = LedModelEntity.createForProduct(102L, "Matrix 64x32", Map.of("resolution", "64x32"), 10L);
        given(ledModelRepository.findAll(any(Sort.class))).willReturn(List.of(pro, compact));
        given(ledInstanceRepository.save(any(LedInstanceEntity.class))).willAnswer(inv -> inv.getArgument(0));

        seeder.run(applicationArguments);

        ArgumentCaptor<FirmwareVersionEntity> firmware = ArgumentCaptor.forClass(FirmwareVersionEntity.class);
        verify(firmwareVersionRepository, times(2)).save(firmware.capture());
        assertThat(firmware.getAllValues()).extracting(FirmwareVersionEntity::getModelId).containsExactly(101L, 102L);
        assertThat(firmware.getAllValues()).extracting(FirmwareVersionEntity::getVersion).containsExactly("0.9.0", "1.0.0");
        assertThat(firmware.getAllValues()).allSatisfy(release -> {
            assertThat(release.getStatus()).isEqualTo(FirmwareStatus.ACTIVE);
            assertThat(release.hasBinary()).isFalse();
        });
        verify(ledInstanceRepository, org.mockito.Mockito.atLeastOnce()).save(instanceCaptor.capture());
        assertThat(instanceCaptor.getAllValues())
                .allSatisfy(device -> assertThat(device.getCurrentFirmwareId()).isEqualTo(900L + device.getModelId()));
    }

    @Test
    @DisplayName("B: A model that already has an uploaded release keeps it; no factory firmware is added")
    void run_modelWithFirmware_keepsExistingRelease() {
        LedModelEntity pro = LedModelEntity.createForProduct(101L, "Matrix 64x64", Map.of("resolution", "64x64"), 10L);
        FirmwareVersionEntity uploaded = FirmwareVersionEntity.create(101L, "1.2.0", "notes", "firmware/101/1.2.0.bin",
                1000L, "b".repeat(64), FirmwareStatus.ACTIVE, 70L, java.time.Instant.now());
        uploaded.setFirmwareId(12L);
        given(ledModelRepository.findAll(any(Sort.class))).willReturn(List.of(pro));
        given(firmwareVersionRepository.findByModelId(101L)).willReturn(List.of(uploaded));
        given(ledInstanceRepository.save(any(LedInstanceEntity.class))).willAnswer(inv -> inv.getArgument(0));

        seeder.run(applicationArguments);

        verify(firmwareVersionRepository, never()).save(any());
        verify(ledInstanceRepository, org.mockito.Mockito.atLeastOnce()).save(instanceCaptor.capture());
        assertThat(instanceCaptor.getAllValues())
                .allSatisfy(device -> assertThat(device.getCurrentFirmwareId()).isEqualTo(12L));
    }
}
