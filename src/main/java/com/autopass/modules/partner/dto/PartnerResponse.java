package com.autopass.modules.partner.dto;

import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.partner.enums.PartnerStatus;
import com.autopass.modules.partner.enums.PartnerType;

import java.time.Instant;

/** Partner view. Never contains the client secret or its hash. */
public record PartnerResponse(Long id, String name, String document, PartnerType partnerType, String clientId,
                              boolean hasCredentials, PartnerStatus status, Instant createdAt) {

    public static PartnerResponse from(Partner p) {
        return new PartnerResponse(p.getId(), p.getName(), p.getDocument(), p.getPartnerType(), p.getClientId(),
                p.hasCredentials(), p.getStatus(), p.getCreatedAt());
    }
}
