package com.autopass.modules.auth.controller;

import com.autopass.modules.auth.dto.OAuthTokenResponse;
import com.autopass.modules.auth.service.OAuthClientService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * OAuth2 token endpoint. Clients authenticate with HTTP Basic (preferred) or with
 * {@code client_id}/{@code client_secret} form parameters.
 */
@RestController
@RequestMapping("/oauth2")
public class OAuthTokenController {

    private final OAuthClientService oauth;

    public OAuthTokenController(OAuthClientService oauth) {
        this.oauth = oauth;
    }

    @PostMapping(path = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<OAuthTokenResponse> token(
            @RequestParam("grant_type") String grantType,
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "client_secret", required = false) String clientSecret,
            @RequestHeader(name = "Authorization", required = false) String authorization) {

        String[] basic = parseBasic(authorization);
        if (basic != null) {
            clientId = basic[0];
            clientSecret = basic[1];
        }
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .header("Pragma", "no-cache")
                .body(oauth.issueToken(grantType, clientId, clientSecret));
    }

    private static String[] parseBasic(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            return null;
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()),
                    StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');
            return colon < 0 ? null : new String[]{decoded.substring(0, colon), decoded.substring(colon + 1)};
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
