package com.lumintra.backend.iam.infrastructure.persistence;

import com.lumintra.backend.iam.application.ManageDesignCriteriaUseCase;
import com.lumintra.backend.iam.application.ManageDesignerCriteriaUseCase;
import com.lumintra.backend.iam.domain.model.DesignCriterionSnapshot;
import com.lumintra.backend.iam.domain.service.InternalEmployeeAccessService;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.infrastructure.bootstrap.DesignCriterionSeeder;
import com.lumintra.backend.iam.infrastructure.persistence.entity.EmployeeEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.RoleEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignCriterionRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.DesignerCriterionRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.EmployeeRepository;
import com.lumintra.backend.shared.exception.iam.DesignCriterionConflictException;
import com.lumintra.backend.shared.exception.iam.DesignCriterionNotFoundException;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The shared criteria list and its link to designers against a real schema. */
@DataJpaTest(
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ActiveProfiles("test")
@ContextConfiguration(classes = DesignCriterionPersistenceTest.Config.class)
class DesignCriterionPersistenceTest {

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = EmployeeEntity.class)
    @EnableJpaRepositories(basePackageClasses = EmployeeRepository.class)
    static class Config {}

    @Autowired EntityManager em;
    @Autowired EmployeeRepository employees;
    @Autowired DesignCriterionRepository criteria;
    @Autowired DesignerCriterionRepository links;

    private ManageDesignCriteriaUseCase catalogue;
    private ManageDesignerCriteriaUseCase designers;
    private DesignCriterionLookupServiceImpl lookup;
    private Long lan;
    private Long staff;

    @BeforeEach
    void setUp() {
        lan = employee("DESIGNER", "lan@example.com", "Lan");
        staff = employee("STAFF", "staff@example.com", "Staff");
        lookup = new DesignCriterionLookupServiceImpl(criteria, links);
        catalogue = new ManageDesignCriteriaUseCase(criteria);
        designers = new ManageDesignerCriteriaUseCase(
                criteria, links, lookup, new EmployeeLookupServiceImpl(employees), new SubjectIsEmployeeId());
    }

    private Long employee(String roleName, String email, String name) {
        RoleEntity role = new RoleEntity();
        role.setRoleName(roleName);
        em.persist(role);
        var account = UserAccountEntity.createCustomerAccount(email, "not-a-real-password");
        account.setAccountType(AccountType.EMPLOYEE);
        account.setStatus(AccountStatus.ACTIVE);
        em.persist(account);
        var employee = EmployeeEntity.createInternal(account, role, name);
        em.persist(employee);
        em.flush();
        return employee.getEmployeeId();
    }

    private Long add(String name) {
        return catalogue.create(name).criterionId();
    }

    private void refresh() {
        em.flush();
        em.clear();
    }

    @Test
    @DisplayName("N/A: names are cleaned and unique ignoring case and spacing, on create and on rename")
    void catalogue_uniqueNames() {
        Long pixel = add("  Pixel   Art ");
        Long anime = add("Anime");

        assertThat(catalogue.list()).extracting(DesignCriterionSnapshot::name).containsExactly("Anime", "Pixel Art");
        assertThatThrownBy(() -> add("pixel art")).isInstanceOf(DesignCriterionConflictException.class);
        assertThatThrownBy(() -> catalogue.rename(anime, "PIXEL ART")).isInstanceOf(DesignCriterionConflictException.class);
        assertThat(catalogue.rename(pixel, "PIXEL ART").name()).isEqualTo("PIXEL ART");
        assertThatThrownBy(() -> catalogue.rename(999L, "X")).isInstanceOf(DesignCriterionNotFoundException.class);
    }

    @Test
    @DisplayName("N: a removed criterion disappears for designers, keeps its name for old commissions, and comes back")
    void catalogue_removeAndRestore() {
        Long anime = add("Anime");
        Long logo = add("Logo");
        designers.replaceFor(lan, List.of(anime, logo));

        catalogue.remove(anime);
        refresh();
        assertThat(catalogue.list()).extracting("name").containsExactly("Logo");
        assertThat(lookup.findByDesignerIds(List.of(lan)).get(lan)).extracting("name").containsExactly("Logo");
        assertThat(lookup.findByIds(List.of(anime))).extracting("name").containsExactly("Anime");
        assertThatThrownBy(() -> designers.replaceFor(lan, List.of(anime)))
                .isInstanceOf(DesignCriterionNotFoundException.class);

        assertThat(add("anime")).isEqualTo(anime);
        refresh();
        assertThat(lookup.findByDesignerIds(List.of(lan)).get(lan)).extracting("name").containsExactly("Logo", "anime");
    }

    @Test
    @DisplayName("N: the new set replaces the old one, duplicates are ignored and an empty set clears it")
    void designer_replace() {
        Long anime = add("Anime");
        Long logo = add("Logo");
        String subject = String.valueOf(lan);

        assertThat(designers.replaceOwn(subject, List.of(anime, anime))).extracting("name").containsExactly("Anime");
        assertThat(designers.replaceOwn(subject, List.of(anime, logo))).extracting("name").containsExactly("Anime", "Logo");
        assertThat(designers.replaceOwn(subject, List.of(logo))).extracting("name").containsExactly("Logo");
        assertThat(designers.listOwn(subject)).extracting("name").containsExactly("Logo");
        assertThat(designers.replaceOwn(subject, List.of())).isEmpty();
    }

    @Test
    @DisplayName("A: criteria can only be set on an active designer")
    void designer_onlyDesigners() {
        Long anime = add("Anime");
        assertThatThrownBy(() -> designers.replaceFor(staff, List.of(anime))).isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> designers.replaceFor(999L, List.of(anime))).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    @DisplayName("N/B: defaults are seeded once and removing them all does not bring them back")
    void seeder_onlyWhenEmpty() {
        var seeder = new DesignCriterionSeeder(criteria);
        seeder.run(null);
        var seeded = catalogue.list();
        assertThat(seeded).isNotEmpty();

        seeded.forEach(item -> catalogue.remove(item.criterionId()));
        seeder.run(null);
        assertThat(catalogue.list()).isEmpty();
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
