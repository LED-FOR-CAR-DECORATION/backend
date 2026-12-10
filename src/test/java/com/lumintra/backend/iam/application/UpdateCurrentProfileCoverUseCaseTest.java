package com.lumintra.backend.iam.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lumintra.backend.iam.api.request.UpdateCurrentProfileCoverRequest;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.infrastructure.persistence.entity.CustomerEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.EmployeeEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.RoleEntity;
import com.lumintra.backend.iam.infrastructure.persistence.entity.UserAccountEntity;
import com.lumintra.backend.iam.infrastructure.persistence.repository.CustomerRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.EmployeeRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class UpdateCurrentProfileCoverUseCaseTest {
    static final String COVER = "https://example.com/cover.png";
    @Mock UserAccountRepository accounts;
    @Mock CustomerRepository customers;
    @Mock EmployeeRepository employees;
    UpdateCurrentProfileCoverUseCase useCase;
    UserAccountEntity account;
    final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @AfterEach
    void detachLogs() {
        ((Logger) LoggerFactory.getLogger(UpdateCurrentProfileCoverUseCase.class)).detachAppender(logs);
    }

    @BeforeEach
    void setup() {
        logs.start();
        ((Logger) LoggerFactory.getLogger(UpdateCurrentProfileCoverUseCase.class)).addAppender(logs);
        useCase =
                new UpdateCurrentProfileCoverUseCase(
                        accounts,
                        customers,
                        employees,
                        new GetCurrentProfileUseCase(accounts, customers, employees));
        account = UserAccountEntity.createCustomerAccount("user@example.com", "hash");
        account.setAccountId(42L);
        account.setStatus(AccountStatus.ACTIVE);
    }

    void account() {
        when(accounts.findById(42L)).thenReturn(Optional.of(account));
    }

    @Test
    @DisplayName("N: Customer cover is saved and name, phone and avatar are untouched")
    void customerSetsCover() {
        account();
        var profile = CustomerEntity.createCustomerFor(account);
        profile.setFullName("An");
        profile.setPhone("0901234567");
        profile.setAvatarUrl("https://example.com/a.png");
        when(customers.findById(42L)).thenReturn(Optional.of(profile));
        var result = useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER));
        verify(customers).saveAndFlush(profile);
        assertThat(profile.getCoverUrl()).isEqualTo(COVER);
        assertThat(profile.getUpdatedAt()).isNotNull();
        assertThat(result.cover()).isEqualTo(COVER);
        assertThat(result.name()).isEqualTo("An");
        assertThat(result.phone()).isEqualTo("0901234567");
        assertThat(result.avatar()).isEqualTo("https://example.com/a.png");
        assertThat(result.roles()).containsExactly("CUSTOMER");
        verifyNoInteractions(employees);
        assertThat(logs.list)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly(
                        "Profile cover updated [accountId=42] [accountType=CUSTOMER] [removed=false]");
        assertThat(logs.list.get(0).getFormattedMessage()).doesNotContain(COVER);
    }

    @Test
    @DisplayName("N: Employee cover is saved on the employee profile")
    void employeeSetsCover() {
        account();
        account.setAccountType(AccountType.EMPLOYEE);
        var profile = new EmployeeEntity();
        var role = new RoleEntity();
        role.setRoleName("staff");
        profile.setRole(role);
        when(employees.findByAccount_AccountId(42L)).thenReturn(Optional.of(profile));
        var result = useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER));
        verify(employees).saveAndFlush(profile);
        assertThat(profile.getCoverUrl()).isEqualTo(COVER);
        assertThat(result.cover()).isEqualTo(COVER);
        assertThat(result.roles()).containsExactly("STAFF");
        verifyNoInteractions(customers);
    }

    @Test
    @DisplayName("B: Null cover removes the existing cover")
    void removeCover() {
        account();
        var profile = CustomerEntity.createCustomerFor(account);
        profile.setCoverUrl(COVER);
        when(customers.findById(42L)).thenReturn(Optional.of(profile));
        var result = useCase.execute("42", new UpdateCurrentProfileCoverRequest("  "));
        assertThat(profile.getCoverUrl()).isNull();
        assertThat(result.cover()).isNull();
    }

    @Test
    @DisplayName("A: Invalid authenticated subjects cannot touch storage")
    void invalidSubjects() {
        for (String subject : new String[] {null, "abc", "0", "-1"}) {
            assertThatThrownBy(
                            () -> useCase.execute(subject, new UpdateCurrentProfileCoverRequest(COVER)))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
        verifyNoInteractions(accounts, customers, employees);
    }

    @Test
    @DisplayName("A: Missing account cannot set a cover")
    void missingAccount() {
        assertThatThrownBy(() -> useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER)))
                .isInstanceOf(UserNotFoundException.class);
        verifyNoInteractions(customers, employees);
    }

    @Test
    @DisplayName("A: Inactive account is denied before profile writes")
    void inactiveAccount() {
        account();
        account.setStatus(AccountStatus.SUSPENDED);
        assertThatThrownBy(() -> useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(customers, employees);
    }

    @Test
    @DisplayName("A: Missing customer profile is not created implicitly")
    void missingCustomer() {
        account();
        assertThatThrownBy(() -> useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER)))
                .isInstanceOf(UserNotFoundException.class);
        verify(customers, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("A: Database read outage propagates instead of becoming not found")
    void readOutage() {
        when(accounts.findById(42L)).thenThrow(new DataAccessResourceFailureException("offline"));
        assertThatThrownBy(() -> useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER)))
                .isInstanceOf(DataAccessResourceFailureException.class);
        verifyNoInteractions(customers, employees);
    }

    @Test
    @DisplayName("A: Flush failure propagates instead of returning a successful update")
    void writeFailure() {
        account();
        var profile = CustomerEntity.createCustomerFor(account);
        when(customers.findById(42L)).thenReturn(Optional.of(profile));
        when(customers.saveAndFlush(profile))
                .thenThrow(new DataAccessResourceFailureException("disk full"));
        assertThatThrownBy(() -> useCase.execute("42", new UpdateCurrentProfileCoverRequest(COVER)))
                .isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(logs.list).isEmpty();
    }
}
