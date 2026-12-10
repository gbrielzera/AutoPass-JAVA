package com.autopass.modules.auth.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.auth.dto.OAuthTokenResponse;
import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.partner.repository.PartnerRepository;
import com.autopass.security.TokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * OAuth2 {@code client_credentials} grant for integrated partners.
 */
@Service
public class OAuthClientService {

    static final String CLIENT_CREDENTIALS = "client_credentials";

    private final PartnerRepository partners;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    /** Compared against when the client id is unknown, so response time does not reveal valid ids. */
    private final String dummyHash;

    public OAuthClientService(PartnerRepository partners, PasswordEncoder passwordEncoder,
                              TokenService tokenService) {
        this.partners = partners;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.dummyHash = passwordEncoder.encode("not-a-real-secret");
    }

    @Transactional(readOnly = true)
    public OAuthTokenResponse issueToken(String grantType, String clientId, String clientSecret) {
        if (!CLIENT_CREDENTIALS.equals(grantType)) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_GRANT_TYPE);
        }
        if (clientId == null || clientSecret == null) {
            throw new BusinessException(ErrorCode.INVALID_CLIENT);
        }

        Partner partner = partners.findByClientId(clientId).orElse(null);
        String hash = partner != null && partner.hasCredentials() ? partner.getClientSecretHash() : dummyHash;
        boolean secretMatches = passwordEncoder.matches(clientSecret, hash);
        if (partner == null || !partner.hasCredentials() || !secretMatches) {
            throw new BusinessException(ErrorCode.INVALID_CLIENT);
        }
        if (!partner.isActive()) {
            throw new BusinessException(ErrorCode.PARTNER_INACTIVE);
        }

        TokenService.IssuedToken token = tokenService.issueFor(partner);
        return new OAuthTokenResponse(token.value(), "Bearer", token.expiresInSeconds(), token.scope());
    }
}
