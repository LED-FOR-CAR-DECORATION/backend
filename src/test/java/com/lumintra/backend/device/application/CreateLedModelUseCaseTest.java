package com.lumintra.backend.device.application;

import com.lumintra.backend.device.api.request.CreateLedModelRequest;
import com.lumintra.backend.device.api.request.InitialFirmwareRequest;
import com.lumintra.backend.device.api.response.LedModelListResponse;
import com.lumintra.backend.device.domain.model.FirmwareStatus;
import com.lumintra.backend.device.domain.model.LedModelStatus;
import com.lumintra.backend.device.domain.service.FirmwareBinaryStorage;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareVersionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.mapper.LedModelMapper;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.device.DuplicateLedModelNameException;
import com.lumintra.backend.shared.exception.device.InvalidFirmwareBinaryException;
import com.lumintra.backend.shared.exception.media.StorageServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateLedModelUseCaseTest {

    private static final byte[] IMAGE = image(512);
    private static final String KEY_PATTERN = "firmware/new-models/[0-9a-f-]{36}/1\\.0\\.0\\.bin";

    @Mock
    private LedModelRepository ledModelRepository;
    @Mock
    private FirmwareVersionRepository firmwareVersionRepository;
    @Mock
    private FirmwareBinaryStorage binaryStorage;
    @Mock
    private InternalEmployeeAccessService employeeAccess;
    @Mock
    private PlatformTransactionManager transactionManager;

    private LedModelMapper ledModelMapper;
    private CreateLedModelUseCase useCase;

    @BeforeEach
    void setUp() {
        ledModelMapper = new LedModelMapper();
        useCase = new CreateLedModelUseCase(ledModelRepository, firmwareVersionRepository, binaryStorage,
                new FirmwareImageReader(4096), employeeAccess, ledModelMapper,
                new TransactionTemplate(transactionManager));
        lenient().when(employeeAccess.requireActiveEmployeeId("8", Set.of("ADMIN", "MANAGER"))).thenReturn(80L);
        lenient().when(ledModelRepository.save(any(LedModelEntity.class))).thenAnswer(invocation -> {
            LedModelEntity entity = invocation.getArgument(0);
            entity.setModelId(105L);
            return entity;
        });
        lenient().when(firmwareVersionRepository.saveAndFlush(any(FirmwareVersionEntity.class)))
                .thenAnswer(invocation -> {
                    FirmwareVersionEntity entity = invocation.getArgument(0);
                    entity.setFirmwareId(55L);
                    return entity;
                });
    }

    private static byte[] image(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xE9;
        return bytes;
    }

    private static InitialFirmwareRequest firmware(byte[] content) {
        return new InitialFirmwareRequest(
                new MockMultipartFile("file", "app.bin", "application/octet-stream", content), "1.0.0", "  First release  ");
    }

    private static CreateLedModelRequest modelRequest() {
        return new CreateLedModelRequest("Matrix", 0L, new CreateLedModelRequest.LedSpecRequest(64, 64, List.of()));
    }

    @Test
    @DisplayName("DEV-02 UTCID01 [N]: Create standalone LED model with positive stock succeeds and sets status ACTIVE")
    void execute_validRequestWithPositiveStock_createsActiveModel() {
        CreateLedModelRequest request = new CreateLedModelRequest(
                "Lumintra Matrix 64x64 Pro V2",
                25L,
                new CreateLedModelRequest.LedSpecRequest(
                        64,
                        64,
                        List.of(
                                new CreateLedModelRequest.SpecAttributeRequest("Điện áp", "5V USB-C"),
                                new CreateLedModelRequest.SpecAttributeRequest("Khoảng cách điểm ảnh", "P4 (4mm)")
                        )
                )
        );

        when(ledModelRepository.existsByModelNameIgnoreCase("Lumintra Matrix 64x64 Pro V2")).thenReturn(false);
        when(ledModelRepository.save(any(LedModelEntity.class))).thenAnswer(invocation -> {
            LedModelEntity entity = invocation.getArgument(0);
            entity.setModelId(101L);
            return entity;
        });

        LedModelListResponse.LedModelItem result = useCase.execute("8", request, firmware(IMAGE));

        assertThat(result).isNotNull();
        assertThat(result.modelId()).isEqualTo(101L);
        assertThat(result.productId()).isNull();
        assertThat(result.modelName()).isEqualTo("Lumintra Matrix 64x64 Pro V2");
        assertThat(result.stockQuantity()).isEqualTo(25L);
        assertThat(result.status()).isEqualTo(LedModelStatus.ACTIVE);
        assertThat(result.isLowStock()).isFalse();

        assertThat(result.spec()).isNotNull();
        assertThat(result.spec().widthPx()).isEqualTo(64);
        assertThat(result.spec().heightPx()).isEqualTo(64);
        assertThat(result.spec().attributes()).hasSize(2);
        assertThat(result.spec().attributes().get(0).label()).isEqualTo("Điện áp");
        assertThat(result.spec().attributes().get(0).value()).isEqualTo("5V USB-C");
        assertThat(result.spec().attributes().get(1).label()).isEqualTo("Khoảng cách điểm ảnh");
        assertThat(result.spec().attributes().get(1).value()).isEqualTo("P4 (4mm)");

        ArgumentCaptor<LedModelEntity> captor = ArgumentCaptor.forClass(LedModelEntity.class);
        verify(ledModelRepository).save(captor.capture());
        LedModelEntity savedEntity = captor.getValue();
        assertThat(savedEntity.getModelName()).isEqualTo("Lumintra Matrix 64x64 Pro V2");
        assertThat(savedEntity.getWidthPx()).isEqualTo(64);
        assertThat(savedEntity.getHeightPx()).isEqualTo(64);
        assertThat(savedEntity.getStockQuantity()).isEqualTo(25L);
        assertThat(savedEntity.getStatus()).isEqualTo(LedModelStatus.ACTIVE);
        assertThat(savedEntity.getProductId()).isNull();

        Map<String, Object> spec = savedEntity.getSpec();
        assertThat(spec).containsEntry("widthPx", 64).containsEntry("heightPx", 64);
        assertThat(spec.get("attributes")).isInstanceOf(List.class);
    }

    @Test
    @DisplayName("DEV-02 UTCID02 [N]: Create standalone LED model with zero stock sets status OUT_OF_STOCK")
    void execute_validRequestWithZeroStock_createsOutOfStockModel() {
        CreateLedModelRequest request = new CreateLedModelRequest(
                "Lumintra Matrix 32x32 Mini",
                0L,
                new CreateLedModelRequest.LedSpecRequest(
                        32,
                        32,
                        List.of(new CreateLedModelRequest.SpecAttributeRequest("Voltage", "5V"))
                )
        );

        when(ledModelRepository.existsByModelNameIgnoreCase("Lumintra Matrix 32x32 Mini")).thenReturn(false);
        when(ledModelRepository.save(any(LedModelEntity.class))).thenAnswer(invocation -> {
            LedModelEntity entity = invocation.getArgument(0);
            entity.setModelId(102L);
            return entity;
        });

        LedModelListResponse.LedModelItem result = useCase.execute("8", request, firmware(IMAGE));

        assertThat(result).isNotNull();
        assertThat(result.modelId()).isEqualTo(102L);
        assertThat(result.stockQuantity()).isEqualTo(0L);
        assertThat(result.status()).isEqualTo(LedModelStatus.OUT_OF_STOCK);
        assertThat(result.isLowStock()).isTrue();
    }

    @Test
    @DisplayName("DEV-02 UTCID03 [A]: Duplicate modelName throws DuplicateLedModelNameException (409)")
    void execute_duplicateModelName_throwsDuplicateException() {
        CreateLedModelRequest request = new CreateLedModelRequest(
                "Lumintra Matrix 64x64 Pro",
                10L,
                new CreateLedModelRequest.LedSpecRequest(
                        64,
                        64,
                        List.of()
                )
        );

        when(ledModelRepository.existsByModelNameIgnoreCase("Lumintra Matrix 64x64 Pro")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute("8", request, firmware(IMAGE)))
                .isInstanceOf(DuplicateLedModelNameException.class)
                .hasMessageContaining("Lumintra Matrix 64x64 Pro");

        verify(ledModelRepository).existsByModelNameIgnoreCase("Lumintra Matrix 64x64 Pro");
        verifyNoInteractions(binaryStorage, firmwareVersionRepository, transactionManager);
    }

    @Test
    @DisplayName("DEV-02 UTCID04 [B]: Model name with leading/trailing whitespace is trimmed before check and save")
    void execute_nameWithWhitespace_trimsName() {
        CreateLedModelRequest request = new CreateLedModelRequest(
                "   Lumintra Matrix 128x64 Ultra   ",
                5L,
                new CreateLedModelRequest.LedSpecRequest(
                        128,
                        64,
                        List.of()
                )
        );

        when(ledModelRepository.existsByModelNameIgnoreCase("Lumintra Matrix 128x64 Ultra")).thenReturn(false);
        when(ledModelRepository.save(any(LedModelEntity.class))).thenAnswer(invocation -> {
            LedModelEntity entity = invocation.getArgument(0);
            entity.setModelId(103L);
            return entity;
        });

        LedModelListResponse.LedModelItem result = useCase.execute("8", request, firmware(IMAGE));

        assertThat(result.modelName()).isEqualTo("Lumintra Matrix 128x64 Ultra");
        verify(ledModelRepository).existsByModelNameIgnoreCase("Lumintra Matrix 128x64 Ultra");
    }

    @Test
    @DisplayName("DEV-02 UTCID05 [N]: Preserves exact display order of specification attributes in JSONB spec")
    void execute_preservesOrderedAttributes() {
        CreateLedModelRequest request = new CreateLedModelRequest(
                "Lumintra Custom Spec Model",
                15L,
                new CreateLedModelRequest.LedSpecRequest(
                        16,
                        16,
                        List.of(
                                new CreateLedModelRequest.SpecAttributeRequest("Attr 1", "Val 1"),
                                new CreateLedModelRequest.SpecAttributeRequest("Attr 2", "Val 2"),
                                new CreateLedModelRequest.SpecAttributeRequest("Attr 3", "Val 3"),
                                new CreateLedModelRequest.SpecAttributeRequest("Attr 4", "Val 4")
                        )
                )
        );

        when(ledModelRepository.existsByModelNameIgnoreCase("Lumintra Custom Spec Model")).thenReturn(false);
        when(ledModelRepository.save(any(LedModelEntity.class))).thenAnswer(invocation -> {
            LedModelEntity entity = invocation.getArgument(0);
            entity.setModelId(104L);
            return entity;
        });

        LedModelListResponse.LedModelItem result = useCase.execute("8", request, firmware(IMAGE));

        List<LedModelListResponse.SpecAttribute> attributes = result.spec().attributes();
        assertThat(attributes).hasSize(4);
        assertThat(attributes.get(0).label()).isEqualTo("Attr 1");
        assertThat(attributes.get(1).label()).isEqualTo("Attr 2");
        assertThat(attributes.get(2).label()).isEqualTo("Attr 3");
        assertThat(attributes.get(3).label()).isEqualTo("Attr 4");
    }

    @Test
    @DisplayName("DEV-02 [N]: The first firmware is stored before the transaction and saved ACTIVE with the model")
    void execute_savesModelWithActiveFirmware() {
        LedModelListResponse.LedModelItem result = useCase.execute("8", modelRequest(), firmware(IMAGE));

        ArgumentCaptor<FirmwareVersionEntity> captor = ArgumentCaptor.forClass(FirmwareVersionEntity.class);
        InOrder order = inOrder(binaryStorage, transactionManager, ledModelRepository, firmwareVersionRepository);
        order.verify(binaryStorage).upload(matches(KEY_PATTERN), eq(IMAGE));
        order.verify(transactionManager).getTransaction(any());
        order.verify(ledModelRepository).save(any(LedModelEntity.class));
        order.verify(firmwareVersionRepository).saveAndFlush(captor.capture());
        order.verify(transactionManager).commit(any());

        FirmwareVersionEntity release = captor.getValue();
        assertThat(release.getModelId()).isEqualTo(105L);
        assertThat(release.getStatus()).isEqualTo(FirmwareStatus.ACTIVE);
        assertThat(release.getStorageObjectKey()).matches(KEY_PATTERN);
        assertThat(release.getFileSizeBytes()).isEqualTo(512L);
        assertThat(release.getSha256()).isEqualTo(FirmwareImageReader.sha256Hex(IMAGE));
        assertThat(release.getChangelog()).isEqualTo("First release");
        assertThat(release.getUploadedByEmployeeId()).isEqualTo(80L);
        assertThat(result.activeFirmware().firmwareId()).isEqualTo(55L);
        assertThat(result.activeFirmware().version()).isEqualTo("1.0.0");
        assertThat(result.activeFirmware().installedDeviceCount()).isZero();
        verify(binaryStorage, never()).delete(anyString());
    }

    @Test
    @DisplayName("DEV-02 [A]: An invalid firmware file creates nothing")
    void execute_invalidFirmware_createsNothing() {
        byte[] notEsp32 = new byte[512];

        assertThatThrownBy(() -> useCase.execute("8", modelRequest(), firmware(notEsp32)))
                .isInstanceOf(InvalidFirmwareBinaryException.class).hasMessageContaining("0xE9");
        verifyNoInteractions(ledModelRepository, firmwareVersionRepository, binaryStorage, transactionManager);
    }

    @Test
    @DisplayName("DEV-02 [A]: A storage failure leaves no model behind")
    void execute_storageFails_createsNothing() {
        doThrow(new StorageServiceException("bucket unavailable", null)).when(binaryStorage).upload(anyString(), any());

        assertThatThrownBy(() -> useCase.execute("8", modelRequest(), firmware(IMAGE)))
                .isInstanceOf(StorageServiceException.class);
        verify(ledModelRepository, never()).save(any());
        verifyNoInteractions(firmwareVersionRepository, transactionManager);
    }

    @Test
    @DisplayName("DEV-02 [A]: A failed firmware insert rolls the model back and deletes the stored binary")
    void execute_firmwareSaveFails_rollsBackAndDeletesBinary() {
        when(firmwareVersionRepository.saveAndFlush(any(FirmwareVersionEntity.class)))
                .thenThrow(new DataIntegrityViolationException("constraint"));

        assertThatThrownBy(() -> useCase.execute("8", modelRequest(), firmware(IMAGE)))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
        verify(binaryStorage).delete(matches(KEY_PATTERN));
    }

    @Test
    @DisplayName("DEV-02 [A]: A failed commit deletes the stored binary")
    void execute_commitFails_deletesBinary() {
        doThrow(new TransactionSystemException("commit failed")).when(transactionManager).commit(any());

        assertThatThrownBy(() -> useCase.execute("8", modelRequest(), firmware(IMAGE)))
                .isInstanceOf(TransactionSystemException.class);
        verify(binaryStorage).delete(matches(KEY_PATTERN));
    }

    @Test
    @DisplayName("DEV-02 [A]: A caller without an active ADMIN or MANAGER role is rejected before any work")
    void execute_callerNotAllowed_isRejected() {
        when(employeeAccess.requireActiveEmployeeId("9", Set.of("ADMIN", "MANAGER")))
                .thenThrow(new AccessDeniedException("Authorized internal role is required."));

        assertThatThrownBy(() -> useCase.execute("9", modelRequest(), firmware(IMAGE)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(ledModelRepository, firmwareVersionRepository, binaryStorage, transactionManager);
    }
}
