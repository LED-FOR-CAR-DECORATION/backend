package com.lumintra.backend.device;

import com.lumintra.backend.device.domain.model.LedInstanceStatus;
import com.lumintra.backend.device.domain.model.OtaSessionStatus;
import com.lumintra.backend.device.infrastructure.persistence.entity.FirmwareOtaSessionEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.infrastructure.persistence.entity.LedModelEntity;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareOtaSessionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.FirmwareVersionRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedInstanceRepository;
import com.lumintra.backend.device.infrastructure.persistence.repository.LedModelRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ota_session_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=CHARACTER;DB_CLOSE_DELAY=-1",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")
@ContextConfiguration(classes = FirmwareOtaSessionPersistenceTest.Config.class)
class FirmwareOtaSessionPersistenceTest {

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = LedModelEntity.class)
    @EnableJpaRepositories(basePackageClasses = LedModelRepository.class)
    static class Config {}

    @Autowired private FirmwareOtaSessionRepository sessionRepository;
    @Autowired private LedInstanceRepository instanceRepository;
    @Autowired private LedModelRepository modelRepository;
    @Autowired private FirmwareVersionRepository firmwareRepository;

    private Long modelId;
    private Long firmwareId;
    private Long deviceOne;
    private Long deviceTwo;

    @BeforeEach
    void setUp() {
        modelId = DeviceFixtures.model(modelRepository, "OTA Model");
        firmwareId = DeviceFixtures.firmware(firmwareRepository, modelId, "1.0.0");
        deviceOne = DeviceFixtures.device(instanceRepository, modelId, "SN-OTA-1", "AA:BB:CC:00:00:01");
        deviceTwo = DeviceFixtures.device(instanceRepository, modelId, "SN-OTA-2", "AA:BB:CC:00:00:02");
    }

    private FirmwareOtaSessionEntity session(String hashChar, Long deviceId) {
        return FirmwareOtaSessionEntity.issue(hashChar.repeat(64), deviceId, firmwareId, "0".repeat(32),
                Instant.parse("2026-11-23T10:10:00Z"));
    }

    @Test
    @DisplayName("DEV-21 Persistence [N]: Sessions are found by device and status, and by token hash")
    void lookups_byDeviceStatusAndTokenHash() {
        FirmwareOtaSessionEntity open = sessionRepository.save(session("a", deviceOne));
        FirmwareOtaSessionEntity revoked = session("b", deviceOne);
        revoked.revoke();
        sessionRepository.save(revoked);
        sessionRepository.save(session("c", deviceTwo));

        assertThat(sessionRepository.findByLedInstanceIdAndStatus(deviceOne, OtaSessionStatus.ISSUED))
                .extracting(FirmwareOtaSessionEntity::getSessionId).containsExactly(open.getSessionId());
        assertThat(sessionRepository.findByTokenHash("a".repeat(64))).get()
                .extracting(FirmwareOtaSessionEntity::getNonce, FirmwareOtaSessionEntity::getDownloadAttempts)
                .containsExactly("0".repeat(32), 0);
        assertThat(sessionRepository.findByTokenHash("d".repeat(64))).isEmpty();
    }

    @Test
    @DisplayName("DEV-21 Persistence [A]: The same token hash cannot be stored twice")
    void tokenHash_isUnique() {
        sessionRepository.saveAndFlush(session("e", deviceOne));

        assertThatThrownBy(() -> sessionRepository.saveAndFlush(session("e", deviceTwo)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("DEV-21 Persistence [N]: The device row lock query loads the device")
    void findByIdForUpdate_loadsDevice() {
        LedInstanceEntity device = instanceRepository.save(LedInstanceEntity.createWithState(
                modelId, "SN-LOCK", "AA:BB:CC:00:00:99", 55L, "Car", LedInstanceStatus.BOUND,
                Instant.now(), Instant.now(), Instant.now()));

        assertThat(instanceRepository.findByIdForUpdate(device.getInstanceId())).get()
                .extracting(LedInstanceEntity::getSerialNumber).isEqualTo("SN-LOCK");
        assertThat(instanceRepository.findByIdForUpdate(-1L)).isEmpty();
    }
}
