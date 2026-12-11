package com.lumintra.backend.store.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "Bundle")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Gói
hội viênEntity
{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "Bundle_id")
    private Long Gói
    hội viênId;

    @Column(name = "product_id", nullable = false, unique = true)
    private Long productId;

    @Column(name = "Bundle_name", nullable = false, length = 255)
    private String Gói
    hội viênName;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "original_price", precision = 12, scale = 2)
    private BigDecimal originalPrice;

    @Column(name = "Bundle_price", precision = 12, scale = 2)
    private BigDecimal Gói
    hội viênPrice;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "start_at")
    private Instant startAt;

    @Column(name = "end_at")
    private Instant endAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    public static Gói hội

    viênEntity create(
            Long productId,
            String BundleName,
            String description,
            BigDecimal originalPrice,
            BigDecimal BundlePrice,
            String status,
            Instant startAt,
            Instant endAt) {
        BundleEntity entity = new BundleEntity();
        entity.setProductId(productId);
        entity.setGói hội

    viênName(BundleName);
        entity.setDescription(description);
        entity.setOriginalPrice(originalPrice);
        entity.setBundlePrice(BundlePrice);
        entity.setStatus(status);
        entity.setStartAt(startAt);
        entity.setEndAt(endAt);
        return entity;
    }
}
