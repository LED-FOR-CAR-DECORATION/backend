package com.lumintra.backend.character.application;

import com.lumintra.backend.character.api.response.CharacterDetailResponse;
import com.lumintra.backend.character.api.response.CharacterVersionResponse;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterEntity;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterVersionEntity;
import com.lumintra.backend.character.infrastructure.persistence.mapper.CharacterVersionMapper;
import com.lumintra.backend.character.infrastructure.persistence.mapper.DesignerCharacterMapper;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterRepository;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterVersionRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.character.CharacterNotFoundException;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * PERF-12: character + versions in one call. Same access rule as {@link ListCharacterVersionsUseCase}: the owning
 * DESIGNER, or any MANAGER/ADMIN.
 */
@Service
@RequiredArgsConstructor
public class GetCharacterDetailUseCase {

    private static final Set<String> DESIGNER_ROLE = Set.of("DESIGNER");
    private static final Set<String> MANAGEMENT_ROLES = Set.of("MANAGER", "ADMIN");

    private final InternalEmployeeAccessService internalEmployeeAccessService;
    private final CharacterRepository characterRepository;
    private final CharacterVersionRepository characterVersionRepository;
    private final ProductLookupService productLookupService;
    private final CharacterVersionMapper characterVersionMapper;

    @Transactional(readOnly = true)
    public CharacterDetailResponse execute(String subject, boolean isManagerOrAdmin, Long characterId) {
        Long callerEmployeeId = internalEmployeeAccessService.requireActiveEmployeeId(
                subject, isManagerOrAdmin ? MANAGEMENT_ROLES : DESIGNER_ROLE);

        CharacterEntity character = characterRepository.findById(characterId)
                .orElseThrow(() -> new CharacterNotFoundException(characterId));
        if (!isManagerOrAdmin && !character.isOwnedBy(callerEmployeeId)) {
            throw new AccessDeniedException("Access is denied. You can only inspect characters created by your account.");
        }

        List<CharacterVersionEntity> versions = characterVersionRepository
                .findByCharacter_CharacterIdOrderByVersionNumberDesc(characterId);
        Set<Long> productIds = versions.stream()
                .map(CharacterVersionEntity::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, ProductSnapshot> products = productIds.isEmpty()
                ? Collections.emptyMap()
                : productLookupService.findSnapshotsByIds(productIds);
        List<CharacterVersionResponse> versionResponses = versions.stream()
                .map(version -> characterVersionMapper.toResponse(version, products))
                .toList();

        return new CharacterDetailResponse(DesignerCharacterMapper.toItem(character, versions), versionResponses);
    }
}
