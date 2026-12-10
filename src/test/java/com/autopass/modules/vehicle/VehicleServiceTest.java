package com.autopass.modules.vehicle;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.service.UserService;
import com.autopass.modules.vehicle.dto.CreateVehicleRequest;
import com.autopass.modules.vehicle.dto.UpdateVehicleRequest;
import com.autopass.modules.vehicle.dto.VehicleResponse;
import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.vehicle.enums.VehicleType;
import com.autopass.modules.vehicle.repository.VehicleRepository;
import com.autopass.modules.vehicle.service.VehicleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VehicleServiceTest {

    @Mock VehicleRepository vehicles;
    @Mock UserService userService;
    @InjectMocks VehicleService service;

    private final User owner = new User("Maria", "maria@example.com", "hash", "52998224725", Role.DRIVER);

    @Test
    void createNormalizesPlate() {
        when(userService.getActiveUser(1L)).thenReturn(owner);
        when(vehicles.existsByPlate("ABC1D23")).thenReturn(false);
        when(vehicles.save(any(Vehicle.class))).thenAnswer(inv -> inv.getArgument(0));

        VehicleResponse response = service.create(1L,
                new CreateVehicleRequest("abc-1d23", "Gol", "VW", "Prata", VehicleType.CAR));

        assertThat(response.plate()).isEqualTo("ABC1D23");
    }

    @Test
    void createRejectsDuplicatePlate() {
        when(userService.getActiveUser(1L)).thenReturn(owner);
        when(vehicles.existsByPlate("ABC1234")).thenReturn(true);

        assertThatThrownBy(() -> service.create(1L,
                new CreateVehicleRequest("ABC1234", "Gol", "VW", "Prata", VehicleType.CAR)))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.PLATE_ALREADY_EXISTS);
        verify(vehicles, never()).save(any());
    }

    @Test
    void vehicleOfAnotherUserIsReportedAsNotFound() {
        when(vehicles.findByIdAndOwnerId(5L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(1L, 5L))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void inactiveVehicleCannotBeUpdated() {
        Vehicle vehicle = new Vehicle(owner, "ABC1234", "Gol", "VW", "Prata", VehicleType.CAR);
        vehicle.deactivate();
        when(vehicles.findByIdAndOwnerId(5L, 1L)).thenReturn(Optional.of(vehicle));

        assertThatThrownBy(() -> service.update(1L, 5L,
                new UpdateVehicleRequest("Gol", "VW", "Preto", VehicleType.CAR)))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.VEHICLE_INACTIVE);
    }
}
