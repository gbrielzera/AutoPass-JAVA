package com.autopass.modules.tag.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AssociateTagRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{6,40}$", message = "must have 6 to 40 letters, digits or hyphens")
        String code) {
}
