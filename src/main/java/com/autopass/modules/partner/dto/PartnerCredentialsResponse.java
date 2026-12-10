package com.autopass.modules.partner.dto;

/**
 * Returned exactly once, when credentials are created or rotated. Only the hash is stored,
 * so the secret cannot be shown again.
 */
public record PartnerCredentialsResponse(PartnerResponse partner, String clientId, String clientSecret,
                                         String note) {

    public static PartnerCredentialsResponse of(PartnerResponse partner, String clientSecret) {
        return new PartnerCredentialsResponse(partner, partner.clientId(), clientSecret,
                "Store the client secret now: it cannot be retrieved again.");
    }
}
