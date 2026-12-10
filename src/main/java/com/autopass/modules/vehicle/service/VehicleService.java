package com.autopass.modules.vehicle.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.service.UserService;
import com.autopass.modules.vehicle.dto.CreateVehicleRequest;
import com.autopass.modules.vehicle.dto.UpdateVehicleRequest;
import com.autopass.modules.vehicle.dto.VehicleResponse;
import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.vehicle.repository.VehicleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class VehicleService {

    private final VehicleRepository vehicles;
    private final UserService userService;

    public VehicleService(VehicleRepository vehicles, UserService userService) {
        this.vehicles = vehicles;
        this.userService = userService;
    }

    @Transactional
    public VehicleResponse create(Long ownerId, CreateVehicleRequest request) {
        User owner = userService.getActiveUser(ownerId);
        String plate = normalizePlate(request.plate());
        if (vehicles.existsByPlate(plate)) {
            throw new BusinessException(ErrorCode.PLATE_ALREADY_EXISTS);
        }
        Vehicle vehicle = vehicles.save(new Vehicle(owner, plate, request.model().trim(),
                request.brand().trim(), request.color().trim(), request.vehicleType()));
        return VehicleResponse.from(vehicle);
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> list(Long ownerId) {
        return vehicles.findByOwnerIdOrderByIdAsc(ownerId).stream().map(VehicleResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse get(Long ownerId, Long vehicleId) {
        return VehicleResponse.from(findOwned(ownerId, vehicleId));
    }

    @Transactional
    public VehicleResponse update(Long ownerId, Long vehicleId, UpdateVehicleRequest request) {
        Vehicle vehicle = findOwned(ownerId, vehicleId);
        if (!vehicle.isActive()) {
            throw new BusinessException(ErrorCode.VEHICLE_INACTIVE);
        }
        vehicle.update(request.model().trim(), request.brand().trim(), request.color().trim(),
                request.vehicleType());
        return VehicleResponse.from(vehicle);
    }

    @Transactional
    public void deactivate(Long ownerId, Long vehicleId) {
        findOwned(ownerId, vehicleId).deactivate();
    }

    /**
     * Another user's vehicle is reported as not found, so ids of foreign resources are never confirmed.
     */
    public Vehicle findOwned(Long ownerId, Long vehicleId) {
        return vehicles.findByIdAndOwnerId(vehicleId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Veículo não encontrado."));
    }

    static String normalizePlate(String plate) {
        return plate.replace("-", "").trim().toUpperCase(Locale.ROOT);
    }
}
