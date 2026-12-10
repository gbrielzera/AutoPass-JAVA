package com.autopass.modules.auth;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.auth.dto.LoginRequest;
import com.autopass.modules.auth.dto.TokenResponse;
import com.autopass.modules.auth.service.AuthService;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.repository.UserRepository;
import com.autopass.security.TokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock TokenService tokenService;
    @InjectMocks AuthService service;

    private final User user = new User("Maria", "maria@example.com", "hash", "52998224725", Role.DRIVER);

    @Test
    void loginWithValidCredentialsReturnsBearerToken() {
        when(users.findByEmail("maria@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("senha-segura", "hash")).thenReturn(true);
        when(tokenService.issueFor(user)).thenReturn(new TokenService.IssuedToken("jwt", 3600));

        TokenResponse response = service.login(new LoginRequest("Maria@Example.com", "senha-segura"));

        assertThat(response.accessToken()).isEqualTo("jwt");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600);
    }

    @Test
    void loginWithWrongPasswordFails() {
        when(users.findByEmail("maria@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("errada", "hash")).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginRequest("maria@example.com", "errada")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void loginWithUnknownEmailFailsWithSameError() {
        when(users.findByEmail("x@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("x@example.com", "qualquer")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void loginOfDeactivatedAccountIsForbidden() {
        user.deactivate();
        when(users.findByEmail("maria@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("senha-segura", "hash")).thenReturn(true);

        assertThatThrownBy(() -> service.login(new LoginRequest("maria@example.com", "senha-segura")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.ACCOUNT_DISABLED);
    }
}
