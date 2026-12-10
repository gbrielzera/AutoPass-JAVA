package com.autopass.modules.partner.dto;

import com.autopass.modules.partner.enums.PartnerType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdatePartnerRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull PartnerType partnerType) {
}
