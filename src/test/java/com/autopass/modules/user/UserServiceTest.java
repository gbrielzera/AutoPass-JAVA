package com.autopass.modules.user;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.dto.RegisterRequest;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.repository.UserRepository;
import com.autopass.modules.user.service.UserService;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final RegisterRequest REQUEST =
            new RegisterRequest("Maria Silva", "  Maria@Example.com ", "senha-segura", "529.982.247-25");

    @Mock UserRepository users;
    @Mock WalletRepository wallets;
    @Mock PasswordEncoder passwordEncoder;
    @InjectMocks UserService service;

    @Test
    void registerCreatesDriverWithNormalizedDataAndWallet() {
        when(users.existsByEmail("maria@example.com")).thenReturn(false);
        when(users.existsByCpf("52998224725")).thenReturn(false);
        when(passwordEncoder.encode("senha-segura")).thenReturn("hash");
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User user = service.registerDriver(REQUEST);

        assertThat(user.getEmail()).isEqualTo("maria@example.com");
        assertThat(user.getCpf()).isEqualTo("52998224725");
        assertThat(user.getPassword()).isEqualTo("hash");
        assertThat(user.getRole()).isEqualTo(Role.DRIVER);
        ArgumentCaptor<Wallet> wallet = ArgumentCaptor.forClass(Wallet.class);
        verify(wallets).save(wallet.capture());
        assertThat(wallet.getValue().getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void registerRejectsExistingEmail() {
        when(users.existsByEmail("maria@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.registerDriver(REQUEST))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);
        verify(users, never()).save(any());
        verify(wallets, never()).save(any());
    }

    @Test
    void registerRejectsExistingCpf() {
        when(users.existsByEmail("maria@example.com")).thenReturn(false);
        when(users.existsByCpf("52998224725")).thenReturn(true);

        assertThatThrownBy(() -> service.registerDriver(REQUEST))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.CPF_ALREADY_EXISTS);
    }
}
