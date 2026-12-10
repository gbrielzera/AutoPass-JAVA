package com.autopass.modules.vehicle.repository;

import com.autopass.modules.vehicle.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    boolean existsByPlate(String plate);

    List<Vehicle> findByOwnerIdOrderByIdAsc(Long ownerId);

    /** Ownership-scoped lookup: another user's vehicle is indistinguishable from a missing one. */
    Optional<Vehicle> findByIdAndOwnerId(Long id, Long ownerId);
}
