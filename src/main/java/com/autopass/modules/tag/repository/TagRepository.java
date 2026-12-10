package com.autopass.modules.tag.repository;

import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.enums.TagStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;

public interface TagRepository extends JpaRepository<Tag, Long> {

    boolean existsByCode(String code);

    /** Ownership-scoped lookup through the vehicle's owner. */
    Optional<Tag> findByIdAndVehicleOwnerId(Long id, Long ownerId);

    /** True when the vehicle already has a tag (other than {@code excludedTagId}) in one of the given statuses. */
    boolean existsByVehicleIdAndStatusInAndIdNot(Long vehicleId, Collection<TagStatus> statuses, Long excludedTagId);

    boolean existsByVehicleIdAndStatusIn(Long vehicleId, Collection<TagStatus> statuses);
}
