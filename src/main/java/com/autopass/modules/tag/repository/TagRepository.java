package com.autopass.modules.tag.repository;

import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.enums.TagStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface TagRepository extends JpaRepository<Tag, Long> {

    boolean existsByCode(String code);

    /** Loads the tag with its vehicle and owner in one query (used by the charge flow). */
    @Query("select t from Tag t join fetch t.vehicle v join fetch v.owner where t.code = :code")
    Optional<Tag> findByCodeWithOwner(@Param("code") String code);

    /** Ownership-scoped lookup through the vehicle's owner. */
    Optional<Tag> findByIdAndVehicleOwnerId(Long id, Long ownerId);

    /** True when the vehicle already has a tag (other than {@code excludedTagId}) in one of the given statuses. */
    boolean existsByVehicleIdAndStatusInAndIdNot(Long vehicleId, Collection<TagStatus> statuses, Long excludedTagId);

    boolean existsByVehicleIdAndStatusIn(Long vehicleId, Collection<TagStatus> statuses);
}
