package com.lumintra.backend.commission.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
    name = "commission_pricing_tier_rule",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_comm_tier_rule_tier_config", columnNames = {"tier_id", "config_id"})
    }
)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CommissionPricingTierRuleEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "tier_rule_id")
    private Long tierRuleId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tier_id", nullable = false)
    private CommissionPricingTierEntity tier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "config_id", nullable = false)
    private CommissionPriceConfigEntity config;

    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;

    @Column(name = "allow_customer_input", nullable = false)
    @Builder.Default
    private boolean allowCustomerInput = false;

    @Column(name = "fixed_quantity")
    private Integer fixedQuantity;

    @Column(name = "fixed_text_value", length = 1000)
    private String fixedTextValue;
}
