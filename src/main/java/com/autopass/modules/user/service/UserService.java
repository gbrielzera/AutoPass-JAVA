package com.autopass.modules.user.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.dto.RegisterRequest;
import com.autopass.modules.user.dto.UpdateProfileRequest;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.repository.UserRepository;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.repository.WalletRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserService {

    private final UserRepository users;
    private final WalletRepository wallets;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, WalletRepository wallets, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.wallets = wallets;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Registers a driver and creates the user's wallet in the same transaction.
     */
    @Transactional
    public User registerDriver(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        String cpf = digitsOnly(request.cpf());

        if (users.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        if (users.existsByCpf(cpf)) {
            throw new BusinessException(ErrorCode.CPF_ALREADY_EXISTS);
        }

        User user = users.save(new User(request.name().trim(), email,
                passwordEncoder.encode(request.password()), cpf, Role.DRIVER));
        wallets.save(new Wallet(user));
        return user;
    }

    @Transactional(readOnly = true)
    public User getActiveUser(Long id) {
        User user = users.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Usuário não encontrado."));
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        return user;
    }

    @Transactional
    public User updateProfile(Long id, UpdateProfileRequest request) {
        User user = getActiveUser(id);
        String email = normalizeEmail(request.email());
        if (!email.equals(user.getEmail()) && users.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        user.updateProfile(request.name().trim(), email);
        return user;
    }

    @Transactional
    public void deactivate(Long id) {
        getActiveUser(id).deactivate();
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String digitsOnly(String value) {
        return value.replaceAll("\\D", "");
    }
}
