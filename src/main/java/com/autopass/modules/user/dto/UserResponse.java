package com.autopass.modules.user.dto;

import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.enums.UserStatus;

import java.time.Instant;

/**
 * Public view of a user. Never exposes the password hash.
 */
public record UserResponse(Long id, String name, String email, String cpf, Role role,
                           UserStatus status, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getCpf(),
                user.getRole(), user.getStatus(), user.getCreatedAt());
    }
}
