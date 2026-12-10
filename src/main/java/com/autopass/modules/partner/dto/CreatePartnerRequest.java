package com.autopass.modules.partner.dto;

import com.autopass.modules.partner.enums.PartnerType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.br.CNPJ;

public record CreatePartnerRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @CNPJ String document,
        @NotNull PartnerType partnerType) {
}
