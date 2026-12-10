package com.autopass.security;

import com.autopass.modules.user.enums.Role;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The authenticated user as described by the access token claims.
 */
public record CurrentUser(Long id, Role role) {

    public static CurrentUser from(Jwt jwt) {
        return new CurrentUser(Long.valueOf(jwt.getSubject()), Role.valueOf(jwt.getClaimAsString(TokenService.ROLE_CLAIM)));
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
