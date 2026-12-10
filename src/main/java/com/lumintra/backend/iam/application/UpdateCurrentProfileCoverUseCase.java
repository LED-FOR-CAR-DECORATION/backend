package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.request.UpdateCurrentProfileCoverRequest;
import com.lumintra.backend.iam.api.response.CurrentProfileResponse;
import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;
import com.lumintra.backend.iam.infrastructure.persistence.repository.CustomerRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.EmployeeRepository;
import com.lumintra.backend.iam.infrastructure.persistence.repository.UserAccountRepository;
import com.lumintra.backend.shared.exception.iam.InvalidCredentialsException;
import com.lumintra.backend.shared.exception.iam.UserNotFoundException;

import lombok.RequiredArgsConstructor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Sets or removes the cover image of the authenticated account's profile. Name, phone and avatar
 * are left untouched, so clients that only use PUT /api/users/me keep working unchanged.
 */
@Service
@RequiredArgsConstructor
public class UpdateCurrentProfileCoverUseCase {
    private static final Logger log = LoggerFactory.getLogger(UpdateCurrentProfileCoverUseCase.class);

    private final UserAccountRepository accounts;
    private final CustomerRepository customers;
    private final EmployeeRepository employees;
    private final GetCurrentProfileUseCase getCurrentProfile;

    @Transactional
    public CurrentProfileResponse execute(String subject, UpdateCurrentProfileCoverRequest request) {
        final long id;
        try {
            id = Long.parseLong(subject);
        } catch (NumberFormatException ex) {
            throw new InvalidCredentialsException("Invalid authenticated account.");
        }
        if (id <= 0) throw new InvalidCredentialsException("Invalid authenticated account.");
        var account =
                accounts.findById(id)
                        .orElseThrow(() -> new UserNotFoundException("Account not found."));
        if (account.getStatus() != AccountStatus.ACTIVE)
            throw new AccessDeniedException("Account is not active.");

        if (account.getAccountType() == AccountType.CUSTOMER) {
            var profile =
                    customers
                            .findById(id)
                            .orElseThrow(
                                    () -> new UserNotFoundException("Customer profile not found."));
            profile.setCoverUrl(request.cover());
            profile.setUpdatedAt(Instant.now());
            customers.saveAndFlush(profile);
        } else if (account.getAccountType() == AccountType.EMPLOYEE) {
            var profile =
                    employees
                            .findByAccount_AccountId(id)
                            .orElseThrow(
                                    () -> new UserNotFoundException("Employee profile not found."));
            profile.setCoverUrl(request.cover());
            profile.setUpdatedAt(Instant.now());
            employees.saveAndFlush(profile);
        } else {
            throw new AccessDeniedException("Unsupported account type.");
        }
        // The URL itself is not logged: it is user-supplied and not needed to trace the change.
        log.info(
                "Profile cover updated [accountId={}] [accountType={}] [removed={}]",
                id,
                account.getAccountType(),
                request.cover() == null);
        return getCurrentProfile.execute(subject);
    }
}
