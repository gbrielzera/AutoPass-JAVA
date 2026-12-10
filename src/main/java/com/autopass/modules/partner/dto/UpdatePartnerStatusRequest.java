package com.autopass.modules.partner.dto;

import com.autopass.modules.partner.enums.PartnerStatus;
import jakarta.validation.constraints.NotNull;

public record UpdatePartnerStatusRequest(@NotNull PartnerStatus status) {
}
