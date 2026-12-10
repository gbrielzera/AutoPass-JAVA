package com.autopass.modules.tag.dto;

import com.autopass.modules.tag.enums.TagStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTagStatusRequest(@NotNull TagStatus status) {
}
