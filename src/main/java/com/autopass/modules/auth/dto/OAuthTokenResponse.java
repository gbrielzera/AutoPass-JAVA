package com.autopass.modules.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** RFC 6749 access token response (snake_case field names). */
public record OAuthTokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("token_type") String tokenType,
        @JsonProperty("expires_in") long expiresIn,
        String scope) {
}
