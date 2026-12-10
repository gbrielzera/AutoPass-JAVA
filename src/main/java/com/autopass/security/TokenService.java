package com.autopass.security;

import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
public class TokenService {

    public static final String ISSUER = "autopass";
    public static final String ROLE_CLAIM = "role";
    /** Version of the partner credentials the token was issued for; see {@link TokenStateValidator}. */
    public static final String CREDENTIAL_VERSION_CLAIM = "cver";
    public static final String PARTNER_SCOPES = "charges:write charges:read";

    private final JwtEncoder encoder;
    private final Duration userTtl;
    private final Duration partnerTtl;

    public TokenService(JwtEncoder encoder,
                        @Value("${autopass.jwt.ttl:PT1H}") Duration userTtl,
                        @Value("${autopass.jwt.partner-ttl:PT15M}") Duration partnerTtl) {
        this.encoder = encoder;
        this.userTtl = userTtl;
        this.partnerTtl = partnerTtl;
    }

    public IssuedToken issueFor(User user) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .issuedAt(now)
                .expiresAt(now.plus(userTtl))
                .claim(ROLE_CLAIM, user.getRole().name());
        return encode(claims.build(), userTtl, null);
    }

    public IssuedToken issueFor(Partner partner) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(partner.getId()))
                .issuedAt(now)
                .expiresAt(now.plus(partnerTtl))
                .claim(ROLE_CLAIM, Role.PARTNER.name())
                .claim("scope", PARTNER_SCOPES)
                .claim("client_id", partner.getClientId())
                .claim(CREDENTIAL_VERSION_CLAIM, partner.getCredentialVersion())
                .build();
        return encode(claims, partnerTtl, PARTNER_SCOPES);
    }

    private IssuedToken encode(JwtClaimsSet claims, Duration ttl, String scope) {
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, ttl.toSeconds(), scope);
    }

    public record IssuedToken(String value, long expiresInSeconds, String scope) {

        /** Compatibility for callers that only care about the token and its lifetime. */
        public IssuedToken(String value, long expiresInSeconds) {
            this(value, expiresInSeconds, null);
        }
    }
}
