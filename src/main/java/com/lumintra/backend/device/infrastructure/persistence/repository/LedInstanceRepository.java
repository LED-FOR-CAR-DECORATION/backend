package com.lumintra.backend.device.infrastructure.persistence.repository;

import com.lumintra.backend.device.infrastructure.persistence.entity.LedInstanceEntity;
import com.lumintra.backend.device.domain.model.LedInstanceStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface LedInstanceRepository extends JpaRepository<LedInstanceEntity, Long>, JpaSpecificationExecutor<LedInstanceEntity> {

    boolean existsBySerialNumber(String serialNumber);

    /** Row lock so concurrent OTA session requests for one device are serialised. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM LedInstanceEntity i WHERE i.instanceId = :instanceId")
    Optional<LedInstanceEntity> findByIdForUpdate(@Param("instanceId") Long instanceId);

    boolean existsByMacAddress(String macAddress);

    boolean existsByModelId(Long modelId);

    Optional<LedInstanceEntity> findBySerialNumber(String serialNumber);

    /** PERF-05: in-stock candidates of one model for the staff fulfillment screen. */
    List<LedInstanceEntity> findByModelIdAndStatusOrderByInstanceIdAsc(
            Long modelId, LedInstanceStatus status, Limit limit);


    Optional<LedInstanceEntity> findBySerialNumberAndMacAddress(String serialNumber, String macAddress);

    List<LedInstanceEntity> findBySerialNumberIn(Collection<String> serialNumbers);

    List<LedInstanceEntity> findByMacAddressIn(Collection<String> macAddresses);

    long countByModelIdAndStatus(Long modelId, LedInstanceStatus status);

    @Query(
            value = "SELECT i FROM LedInstanceEntity i WHERE i.ownerCustomerId = :customerId ORDER BY i.boundAt DESC NULLS LAST, i.instanceId DESC",
            countQuery = "SELECT COUNT(i) FROM LedInstanceEntity i WHERE i.ownerCustomerId = :customerId"
    )
    Page<LedInstanceEntity> findAllByOwnerCustomerIdOrderByBoundAtDesc(
            @Param("customerId") Long customerId,
            Pageable pageable);

    /** Number of customer-bound devices recorded on each of the given firmware releases. */
    @Query("""
            SELECT i.currentFirmwareId AS firmwareId, COUNT(i) AS deviceCount
            FROM LedInstanceEntity i
            WHERE i.currentFirmwareId IN :firmwareIds
              AND i.status = LedInstanceStatus.BOUND
            GROUP BY i.currentFirmwareId
            """)
    List<FirmwareInstallCount> countBoundDevicesByFirmwareIds(@Param("firmwareIds") Collection<Long> firmwareIds);

    interface FirmwareInstallCount {
        Long getFirmwareId();

        Long getDeviceCount();
    }

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE LedInstanceEntity i
            SET i.ownerCustomerId = :customerId,
                i.deviceName = :deviceName,
                i.status = LedInstanceStatus.BOUND,
                i.boundAt = :boundAt,
                i.warrantyExpiresAt = :warrantyExpiresAt,
                i.updatedAt = :boundAt
            WHERE i.instanceId = :instanceId
              AND i.status <> LedInstanceStatus.BOUND
            """)
    int bindIfUnbound(
            @Param("instanceId") Long instanceId,
            @Param("customerId") Long customerId,
            @Param("deviceName") String deviceName,
            @Param("boundAt") Instant boundAt,
            @Param("warrantyExpiresAt") Instant warrantyExpiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE LedInstanceEntity i
            SET i.status = :targetStatus,
                i.updatedAt = :updatedAt
            WHERE i.instanceId = :instanceId
              AND i.status = :expectedStatus
            """)
    int updateStatusIfCurrent(
            @Param("instanceId") Long instanceId,
            @Param("expectedStatus") LedInstanceStatus expectedStatus,
            @Param("targetStatus") LedInstanceStatus targetStatus,
            @Param("updatedAt") Instant updatedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE LedInstanceEntity i
            SET i.status = :targetStatus,
                i.updatedAt = :updatedAt
            WHERE i.instanceId IN :instanceIds
              AND i.status IN :expectedStatuses
            """)
    int updateStatusByIdsIfIn(
            @Param("instanceIds") Collection<Long> instanceIds,
            @Param("expectedStatuses") Collection<LedInstanceStatus> expectedStatuses,
            @Param("targetStatus") LedInstanceStatus targetStatus,
            @Param("updatedAt") Instant updatedAt);
}
