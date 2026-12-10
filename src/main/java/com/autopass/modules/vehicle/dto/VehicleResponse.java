package com.autopass.modules.vehicle.dto;

import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.vehicle.enums.VehicleStatus;
import com.autopass.modules.vehicle.enums.VehicleType;

import java.time.Instant;

public record VehicleResponse(Long id, String plate, String model, String brand, String color,
                              VehicleType vehicleType, VehicleStatus status, Instant createdAt) {

    public static VehicleResponse from(Vehicle v) {
        return new VehicleResponse(v.getId(), v.getPlate(), v.getModel(), v.getBrand(), v.getColor(),
                v.getVehicleType(), v.getStatus(), v.getCreatedAt());
    }
}
