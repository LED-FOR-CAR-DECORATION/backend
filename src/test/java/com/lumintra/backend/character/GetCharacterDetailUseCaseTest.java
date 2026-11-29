package com.lumintra.backend.character;

import com.lumintra.backend.character.api.response.CharacterDetailResponse;
import com.lumintra.backend.character.api.response.CharacterVersionResponse;
import com.lumintra.backend.character.application.GetCharacterDetailUseCase;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterEntity;
import com.lumintra.backend.character.infrastructure.persistence.entity.CharacterVersionEntity;
import com.lumintra.backend.character.infrastructure.persistence.mapper.CharacterVersionMapper;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterRepository;
import com.lumintra.backend.character.infrastructure.persistence.repository.CharacterVersionRepository;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.shared.exception.character.CharacterNotFoundException;
import com.lumintra.backend.store.domain.model.ProductSnapshot;
import com.lumintra.backend.store.domain.model.ProductStatus;
import com.lumintra.backend.store.domain.model.ProductType;
import com.lumintra.backend.store.domain.service.ProductLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetCharacterDetailUseCaseTest {

    @Mock private InternalEmployeeAccessService internalEmployeeAccessService;
    @Mock private CharacterRepository characterRepository;
    @Mock private CharacterVersionRepository characterVersionRepository;
    @Mock private ProductLookupService productLookupService;
    @Spy private CharacterVersionMapper characterVersionMapper = new CharacterVersionMapper();

    @InjectMocks private GetCharacterDetailUseCase useCase;

    private static CharacterEntity character() {
        CharacterEntity character = CharacterEntity.create(10L, "Cyber Ninja", "ninja");
        character.setCharacterId(12L);
        return character;
    }

    private static CharacterVersionEntity version(CharacterEntity character, long id, int number, Long productId) {
        CharacterVersionEntity version = CharacterVersionEntity.create(
                character, productId, number, "https://cdn/v" + number + ".gif", "bin/v" + number, number == 2);
        version.setVersionId(id);
        return version;
    }

    @Test
    @DisplayName("PERF-12 UTCID01 [N]: owner gets the summary and every version with store status")
    void execute_owner_returnsSummaryAndVersions() {
        CharacterEntity character = character();
        when(internalEmployeeAccessService.requireActiveEmployeeId("4", Set.of("DESIGNER"))).thenReturn(10L);
        when(characterRepository.findById(12L)).thenReturn(Optional.of(character));
        when(characterVersionRepository.findByCharacter_CharacterIdOrderByVersionNumberDesc(12L))
                .thenReturn(List.of(version(character, 202L, 2, null), version(character, 201L, 1, 108L)));
        when(productLookupService.findSnapshotsByIds(Set.of(108L))).thenReturn(Map.of(108L,
                new ProductSnapshot(108L, "Ninja", ProductType.CHARACTER, null, BigDecimal.TEN, ProductStatus.PUBLISHED)));

        CharacterDetailResponse result = useCase.execute("4", false, 12L);

        assertThat(result.character().characterId()).isEqualTo(12L);
        assertThat(result.character().totalVersions()).isEqualTo(2);
        assertThat(result.character().currentVersion().versionId()).isEqualTo(202L);
        assertThat(result.versions()).extracting(CharacterVersionResponse::versionId).containsExactly(202L, 201L);
        assertThat(result.versions().get(1).productStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("PERF-12 UTCID02 [A]: another designer is denied before versions are loaded")
    void execute_otherDesigner_isDenied() {
        when(internalEmployeeAccessService.requireActiveEmployeeId("5", Set.of("DESIGNER"))).thenReturn(99L);
        when(characterRepository.findById(12L)).thenReturn(Optional.of(character()));

        assertThatThrownBy(() -> useCase.execute("5", false, 12L)).isInstanceOf(AccessDeniedException.class);
        verify(characterVersionRepository, never()).findByCharacter_CharacterIdOrderByVersionNumberDesc(anyLong());
    }

    @Test
    @DisplayName("PERF-12 UTCID03 [N/A]: manager reads any character; unknown id is 404")
    void execute_manager_readsAny_andUnknownIsNotFound() {
        when(internalEmployeeAccessService.requireActiveEmployeeId("1", Set.of("MANAGER", "ADMIN"))).thenReturn(1L);
        when(characterRepository.findById(12L)).thenReturn(Optional.of(character()));
        when(characterVersionRepository.findByCharacter_CharacterIdOrderByVersionNumberDesc(12L)).thenReturn(List.of());

        CharacterDetailResponse result = useCase.execute("1", true, 12L);
        assertThat(result.character().currentVersion()).isNull();
        assertThat(result.versions()).isEmpty();

        when(characterRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> useCase.execute("1", true, 404L)).isInstanceOf(CharacterNotFoundException.class);
    }
}
