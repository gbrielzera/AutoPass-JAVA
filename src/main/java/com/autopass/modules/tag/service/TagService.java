package com.autopass.modules.tag.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.tag.dto.AssociateTagRequest;
import com.autopass.modules.tag.dto.TagResponse;
import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.enums.TagStatus;
import com.autopass.modules.tag.repository.TagRepository;
import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.vehicle.service.VehicleService;
import com.autopass.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class TagService {

    /** A vehicle may hold at most one tag in these statuses; a blocked tag cannot be bypassed with a new one. */
    private static final List<TagStatus> OCCUPYING = List.of(TagStatus.ACTIVE, TagStatus.BLOCKED);

    private final TagRepository tags;
    private final VehicleService vehicleService;

    public TagService(TagRepository tags, VehicleService vehicleService) {
        this.tags = tags;
        this.vehicleService = vehicleService;
    }

    @Transactional
    public TagResponse associate(Long ownerId, Long vehicleId, AssociateTagRequest request) {
        Vehicle vehicle = vehicleService.findOwned(ownerId, vehicleId);
        if (!vehicle.isActive()) {
            throw new BusinessException(ErrorCode.VEHICLE_INACTIVE);
        }
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (tags.existsByCode(code)) {
            throw new BusinessException(ErrorCode.TAG_ALREADY_EXISTS);
        }
        if (tags.existsByVehicleIdAndStatusIn(vehicleId, OCCUPYING)) {
            throw new BusinessException(ErrorCode.VEHICLE_ALREADY_HAS_TAG);
        }
        return TagResponse.from(tags.save(new Tag(vehicle, code)));
    }

    @Transactional(readOnly = true)
    public TagResponse get(CurrentUser caller, Long tagId) {
        return TagResponse.from(findAccessible(caller, tagId));
    }

    /**
     * Owners may toggle their tag between ACTIVE and INACTIVE. Only administrators may block a tag
     * or touch a blocked one.
     */
    @Transactional
    public TagResponse changeStatus(CurrentUser caller, Long tagId, TagStatus target) {
        Tag tag = findAccessible(caller, tagId);
        TagStatus current = tag.getStatus();
        if (target == current) {
            return TagResponse.from(tag);
        }
        if (!caller.isAdmin()) {
            if (current == TagStatus.BLOCKED) {
                throw new BusinessException(ErrorCode.FORBIDDEN,
                        "Tag bloqueada: somente um administrador pode alterá-la.");
            }
            if (target == TagStatus.BLOCKED) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "Somente administradores podem bloquear tags.");
            }
        }

        switch (target) {
            case BLOCKED -> tag.block();
            case INACTIVE -> tag.deactivate();
            case ACTIVE -> {
                if (!tag.getVehicle().isActive()) {
                    throw new BusinessException(ErrorCode.VEHICLE_INACTIVE);
                }
                if (tags.existsByVehicleIdAndStatusInAndIdNot(tag.getVehicle().getId(), OCCUPYING, tag.getId())) {
                    throw new BusinessException(ErrorCode.VEHICLE_ALREADY_HAS_TAG);
                }
                tag.activate();
            }
        }
        return TagResponse.from(tag);
    }

    private Tag findAccessible(CurrentUser caller, Long tagId) {
        var found = caller.isAdmin() ? tags.findById(tagId) : tags.findByIdAndVehicleOwnerId(tagId, caller.id());
        return found.orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Tag não encontrada."));
    }
}
