package com.autopass.modules.auth.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.auth.dto.LoginRequest;
import com.autopass.modules.auth.dto.TokenResponse;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.repository.UserRepository;
import com.autopass.modules.user.service.UserService;
import com.autopass.security.TokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokenService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        User user = users.findByEmail(UserService.normalizeEmail(request.email()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        // Same error for unknown email and wrong password to avoid user enumeration.
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }

        TokenService.IssuedToken token = tokenService.issueFor(user);
        return TokenResponse.bearer(token.value(), token.expiresInSeconds());
    }
}
