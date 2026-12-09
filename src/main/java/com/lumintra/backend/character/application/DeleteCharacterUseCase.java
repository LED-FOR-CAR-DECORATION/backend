package com.lumintra.backend.character.application;

import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterEntity;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterVersionEntity;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterRepository;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterVersionRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.character.CannotDeleteListedCharacterException;
import com.lumintra.backend.shared.exception.character.CharacterNotFoundException;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DeleteCharacterUseCase {

    private static final Logger log = LoggerFactory.getLogger(DeleteCharacterUseCase.class);
    private static final Set<String> DESIGNER_ROLE = Set.of("DESIGNER");

    private final InternalEmployeeAccessService internalEmployeeAccessService;
    private final CharacterRepository characterRepository;
    private final CharacterVersionRepository characterVersionRepository;
    private final ProductLookupService productLookupService;

    @Transactional
    public void execute(String subject, Long characterId) {
        Long callerEmployeeId = internalEmployeeAccessService.requireActiveEmployeeId(subject, DESIGNER_ROLE);

        CharacterEntity character = characterRepository.findById(characterId)
                .orElseThrow(() -> {
                    log.warn("Character deletion rejected: character not found [characterId={}] [callerEmployeeId={}]",
                            characterId, callerEmployeeId);
                    return new CharacterNotFoundException(characterId);
                });

        if (!character.isOwnedBy(callerEmployeeId)) {
            log.warn("Character deletion rejected: forbidden ownership mismatch [characterId={}] [creatorEmployeeId={}] [callerEmployeeId={}]",
                    characterId, character.getCreatorEmployeeId(), callerEmployeeId);
            throw new AccessDeniedException("Access is denied.");
        }

        List<CharacterVersionEntity> versions = characterVersionRepository.findByCharacter_CharacterId(characterId);
        Set<Long> linkedProductIds = versions.stream()
                .map(CharacterVersionEntity::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, ProductSnapshot> snapshots = linkedProductIds.isEmpty()
                ? Map.of()
                : productLookupService.findSnapshotsByIds(linkedProductIds);
        boolean hasListedVersion = linkedProductIds.stream().anyMatch(productId -> {
            ProductSnapshot snap = snapshots.get(productId);
            return snap == null || (snap.status() != ProductStatus.DELETED && snap.status() != ProductStatus.REJECTED);
        });

        if (hasListedVersion) {
            log.warn("Character deletion rejected: character has versions listed on Store [characterId={}] [callerEmployeeId={}]",
                    characterId, callerEmployeeId);
            throw new CannotDeleteListedCharacterException(characterId);
        }

        if (!versions.isEmpty()) {
            characterVersionRepository.deleteAll(versions);
        }
        characterRepository.delete(character);

        log.info("Graphic character and unlisted versions deleted successfully [characterId={}] [callerEmployeeId={}] [versionsDeleted={}]",
                characterId, callerEmployeeId, versions.size());
    }
}
