package com.autopass.modules.vehicle.dto;

import com.autopass.modules.vehicle.enums.VehicleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The plate identifies the vehicle and cannot be changed after registration. */
public record UpdateVehicleRequest(
        @NotBlank @Size(max = 80) String model,
        @NotBlank @Size(max = 80) String brand,
        @NotBlank @Size(max = 40) String color,
        @NotNull VehicleType vehicleType) {
}
