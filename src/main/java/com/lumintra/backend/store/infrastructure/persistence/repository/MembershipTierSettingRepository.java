package com.lumintra.backend.store.infrastructure.persistence.repository;

import com.lumintra.backend.store.domain.model.MemberTier;
import com.lumintra.backend.store.infrastructure.persistence.entity.MembershipTierSettingEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MembershipTierSettingRepository extends JpaRepository<MembershipTierSettingEntity, MemberTier> {}
