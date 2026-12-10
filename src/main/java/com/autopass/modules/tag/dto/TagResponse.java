package com.autopass.modules.tag.dto;

import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.enums.TagStatus;

import java.time.Instant;

public record TagResponse(Long id, String code, Long vehicleId, TagStatus status,
                          Instant activatedAt, Instant deactivatedAt) {

    public static TagResponse from(Tag t) {
        return new TagResponse(t.getId(), t.getCode(), t.getVehicle().getId(), t.getStatus(),
                t.getActivatedAt(), t.getDeactivatedAt());
    }
}
