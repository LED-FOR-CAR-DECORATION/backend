package com.lumintra.backend.iam.infrastructure.persistence;

import com.lumintra.backend.iam.api.request.AddDesignerSkillRequest;
import com.lumintra.backend.iam.application.ManageDesignerSkillsUseCase;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.domain.model.EmployeeProfileSnapshot;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.infrastructure.persistence.entity.DesignerSkillEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.EmployeeEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.RoleEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerSkillRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.EmployeeRepository;
import com.lumintra.backend.shared.exception.iam.DesignerSkillConflictException;
import com.lumintra.backend.shared.exception.iam.DesignerSkillNotFoundException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Skill rules and the staff-side skill queries against a real schema. */
@DataJpaTest(
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = DesignerSkillPersistenceTest.Config.class)
class DesignerSkillPersistenceTest {

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = EmployeeEntity.class)
    @EnableJpaRepositories(basePackageClasses = EmployeeRepository.class)
    static class Config {}

    @Autowired EntityManager em;
    @Autowired EmployeeRepository employees;
    @Autowired DesignerSkillRepository skills;

    private ManageDesignerSkillsUseCase useCase;
    private EmployeeLookupServiceImpl employeeLookup;
    private DesignerSkillLookupServiceImpl skillLookup;
    private Long lan;
    private Long minh;

    @BeforeEach
    void setUp() {
        RoleEntity designer = new RoleEntity();
        designer.setRoleName("DESIGNER");
        em.persist(designer);
        lan = designer(designer, "lan@example.com", "Lan", AccountStatus.ACTIVE);
        minh = designer(designer, "minh@example.com", "Minh", AccountStatus.ACTIVE);
        useCase = new ManageDesignerSkillsUseCase(skills, new SubjectIsEmployeeId());
        employeeLookup = new EmployeeLookupServiceImpl(employees);
        skillLookup = new DesignerSkillLookupServiceImpl(skills);
    }

    private Long designer(RoleEntity role, String email, String name, AccountStatus status) {
        var account = UserAccountEntity.createCustomerAccount(email, "not-a-real-password");
        account.setAccountType(AccountType.EMPLOYEE);
        account.setStatus(status);
        em.persist(account);
        var employee = EmployeeEntity.createInternal(account, role, name);
        em.persist(employee);
        em.flush();
        return employee.getEmployeeId();
    }

    private void add(Long designerId, String name) {
        useCase.add(String.valueOf(designerId), new AddDesignerSkillRequest(name));
    }

    @Test
    @DisplayName("N: A designer adds skills; spacing is cleaned and the order is kept")
    void add_listsOwnSkills() {
        add(lan, "  Pixel   art động ");
        add(lan, "Anime");
        add(minh, "Logo");

        assertThat(useCase.list(String.valueOf(lan))).extracting("name").containsExactly("Pixel art động", "Anime");
    }

    @Test
    @DisplayName("A: The same skill in another case or spacing is a duplicate for that designer only")
    void add_duplicate_conflicts() {
        add(lan, "Pixel Art");
        add(minh, "pixel art");

        assertThatThrownBy(() -> add(lan, "pixel  ART"))
                .isInstanceOf(DesignerSkillConflictException.class)
                .extracting("code").isEqualTo("DESIGNER_SKILL_ALREADY_EXISTS");
    }

    @Test
    @DisplayName("B: The 21st skill is refused")
    void add_overLimit_conflicts() {
        for (int i = 0; i < ManageDesignerSkillsUseCase.MAX_SKILLS_PER_DESIGNER; i++) {
            add(lan, "Skill " + i);
        }
        assertThatThrownBy(() -> add(lan, "One more"))
                .extracting("code").isEqualTo("DESIGNER_SKILL_LIMIT_REACHED");
    }

    @Test
    @DisplayName("A: A designer cannot remove another designer's skill")
    void remove_ownOnly() {
        add(lan, "Anime");
        Long skillId = skills.findByEmployeeIdOrderBySkillIdAsc(lan).getFirst().getSkillId();

        assertThatThrownBy(() -> useCase.remove(String.valueOf(minh), skillId))
                .isInstanceOf(DesignerSkillNotFoundException.class);
        useCase.remove(String.valueOf(lan), skillId);
        assertThat(skills.findAll()).isEmpty();
    }

    @Test
    @DisplayName("N: Staff filter designers by skill, combined with the name search")
    void findActiveDesigners_bySkill() {
        add(lan, "Anime");
        add(minh, "ANIME");
        add(minh, "Logo");
        var page = PageRequest.of(0, 5);

        assertThat(employeeLookup.findActiveDesigners(null, "anime", page).getContent())
                .extracting(EmployeeProfileSnapshot::fullName).containsExactly("Lan", "Minh");
        assertThat(employeeLookup.findActiveDesigners("min", " Anime ", page).getContent())
                .extracting(EmployeeProfileSnapshot::fullName).containsExactly("Minh");
        assertThat(employeeLookup.findActiveDesigners(null, "logo", page).getTotalElements()).isEqualTo(1);
        assertThat(employeeLookup.findActiveDesigners(null, page).getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("N: Skill names are distinct ignoring case and skip inactive designers")
    void findActiveDesignerSkillNames_distinctAndActive() {
        RoleEntity role = em.createQuery("from RoleEntity", RoleEntity.class).getSingleResult();
        Long locked = designer(role, "locked@example.com", "Locked", AccountStatus.DELETED);
        add(lan, "Anime");
        add(minh, "Logo");
        skills.saveAndFlush(DesignerSkillEntity.create(minh, "anime"));
        skills.saveAndFlush(DesignerSkillEntity.create(locked, "3D"));

        assertThat(skillLookup.findActiveDesignerSkillNames()).hasSize(2)
                .anySatisfy(name -> assertThat(name).isEqualToIgnoringCase("anime"))
                .contains("Logo");
        assertThat(skillLookup.findSkillNamesByEmployeeIds(List.of(lan, minh)))
                .containsEntry(minh, List.of("Logo", "anime"));
    }

    private static class SubjectIsEmployeeId implements InternalEmployeeAccessService {
        @Override
        public Long requireActiveEmployeeAccountId(String subject, Set<String> allowedRoles) {
            return Long.valueOf(subject);
        }

        @Override
        public Long requireActiveEmployeeId(String subject, Set<String> allowedRoles) {
            return Long.valueOf(subject);
        }
    }
}
