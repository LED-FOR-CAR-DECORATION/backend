package com.lumintra.backend.iam.application;

import com.lumintra.backend.iam.api.response.SignInMethodsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetSignInMethodsUseCase {

    private final SignInAccountResolver accountResolver;

    @Transactional(readOnly = true)
    public SignInMethodsResponse execute(String subject) {
        return SignInAccountResolver.describe(accountResolver.requireActive(subject));
    }
}
