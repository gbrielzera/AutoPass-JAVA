package com.autopass.security;

import com.autopass.modules.partner.enums.PartnerStatus;
import com.autopass.modules.partner.repository.PartnerRepository;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.enums.UserStatus;
import com.autopass.modules.user.repository.UserRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Makes JWTs revocable even though they are stateless: on every request the token's subject must
 * still be active (user not deactivated, partner active and holding the same credential version
 * the token was issued for). Costs one indexed lookup per request.
 */
@Component
public class TokenStateValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2TokenValidatorResult INVALID = OAuth2TokenValidatorResult.failure(
            new OAuth2Error("invalid_token", "The token is no longer valid.", null));

    private final UserRepository users;
    private final PartnerRepository partners;

    public TokenStateValidator(UserRepository users, PartnerRepository partners) {
        this.users = users;
        this.partners = partners;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        try {
            long subject = Long.parseLong(jwt.getSubject());
            String role = jwt.getClaimAsString(TokenService.ROLE_CLAIM);
            boolean valid;
            if (Role.PARTNER.name().equals(role)) {
                Object version = jwt.getClaim(TokenService.CREDENTIAL_VERSION_CLAIM);
                valid = version instanceof Number n
                        && partners.existsByIdAndStatusAndCredentialVersion(subject, PartnerStatus.ACTIVE, n.intValue());
            } else {
                valid = users.existsByIdAndStatus(subject, UserStatus.ACTIVE);
            }
            return valid ? OAuth2TokenValidatorResult.success() : INVALID;
        } catch (RuntimeException e) {
            return INVALID;
        }
    }
}
