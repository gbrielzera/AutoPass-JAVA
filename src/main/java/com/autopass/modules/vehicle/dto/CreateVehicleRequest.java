package com.autopass.modules.vehicle.dto;

import com.autopass.modules.vehicle.enums.VehicleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateVehicleRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}-?[0-9][A-Za-z0-9][0-9]{2}$",
                message = "must be a valid plate (ABC1234 or ABC1D23)")
        String plate,
        @NotBlank @Size(max = 80) String model,
        @NotBlank @Size(max = 80) String brand,
        @NotBlank @Size(max = 40) String color,
        @NotNull VehicleType vehicleType) {
}
