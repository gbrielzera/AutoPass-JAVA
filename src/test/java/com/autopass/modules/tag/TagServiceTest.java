package com.autopass.modules.tag;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.tag.dto.AssociateTagRequest;
import com.autopass.modules.tag.dto.TagResponse;
import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.enums.TagStatus;
import com.autopass.modules.tag.repository.TagRepository;
import com.autopass.modules.tag.service.TagService;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.vehicle.enums.VehicleType;
import com.autopass.modules.vehicle.service.VehicleService;
import com.autopass.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collection;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TagServiceTest {

    private static final CurrentUser OWNER = new CurrentUser(1L, Role.DRIVER);
    private static final CurrentUser ADMIN = new CurrentUser(99L, Role.ADMIN);

    @Mock TagRepository tags;
    @Mock VehicleService vehicleService;
    @InjectMocks TagService service;

    private Vehicle vehicle;
    private Tag tag;

    @BeforeEach
    void setUp() {
        User owner = new User("Maria", "maria@example.com", "hash", "52998224725", Role.DRIVER);
        vehicle = new Vehicle(owner, "ABC1D23", "Gol", "VW", "Prata", VehicleType.CAR);
        ReflectionTestUtils.setField(vehicle, "id", 10L);
        tag = new Tag(vehicle, "TAG-000001");
        ReflectionTestUtils.setField(tag, "id", 20L);
    }

    @Test
    void associateNormalizesCodeAndCreatesActiveTag() {
        when(vehicleService.findOwned(1L, 10L)).thenReturn(vehicle);
        when(tags.existsByCode("TAG-ABC123")).thenReturn(false);
        when(tags.existsByVehicleIdAndStatusIn(eq(10L), anyCollection())).thenReturn(false);
        when(tags.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagResponse response = service.associate(1L, 10L, new AssociateTagRequest(" tag-abc123 "));

        assertThat(response.code()).isEqualTo("TAG-ABC123");
        assertThat(response.status()).isEqualTo(TagStatus.ACTIVE);
    }

    @Test
    void associateRejectsDuplicateCode() {
        when(vehicleService.findOwned(1L, 10L)).thenReturn(vehicle);
        when(tags.existsByCode("TAG-000001")).thenReturn(true);

        assertThatThrownBy(() -> service.associate(1L, 10L, new AssociateTagRequest("TAG-000001")))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.TAG_ALREADY_EXISTS);
    }

    @Test
    void associateRejectsVehicleThatAlreadyHasAnActiveOrBlockedTag() {
        when(vehicleService.findOwned(1L, 10L)).thenReturn(vehicle);
        when(tags.existsByCode("TAG-000002")).thenReturn(false);
        when(tags.existsByVehicleIdAndStatusIn(eq(10L), anyCollection())).thenReturn(true);

        assertThatThrownBy(() -> service.associate(1L, 10L, new AssociateTagRequest("TAG-000002")))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.VEHICLE_ALREADY_HAS_TAG);
        verify(tags, never()).save(any());
    }

    @Test
    void associateRejectsInactiveVehicle() {
        vehicle.deactivate();
        when(vehicleService.findOwned(1L, 10L)).thenReturn(vehicle);

        assertThatThrownBy(() -> service.associate(1L, 10L, new AssociateTagRequest("TAG-000002")))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.VEHICLE_INACTIVE);
    }

    @Test
    void ownerCanDeactivateAndReactivateOwnTag() {
        when(tags.findByIdAndVehicleOwnerId(20L, 1L)).thenReturn(Optional.of(tag));
        when(tags.existsByVehicleIdAndStatusInAndIdNot(eq(10L), anyCollection(), eq(20L))).thenReturn(false);

        assertThat(service.changeStatus(OWNER, 20L, TagStatus.INACTIVE).status()).isEqualTo(TagStatus.INACTIVE);
        assertThat(service.changeStatus(OWNER, 20L, TagStatus.ACTIVE).status()).isEqualTo(TagStatus.ACTIVE);
    }

    @Test
    void ownerCannotBlockTag() {
        when(tags.findByIdAndVehicleOwnerId(20L, 1L)).thenReturn(Optional.of(tag));

        assertThatThrownBy(() -> service.changeStatus(OWNER, 20L, TagStatus.BLOCKED))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(tag.getStatus()).isEqualTo(TagStatus.ACTIVE);
    }

    @Test
    void ownerCannotChangeABlockedTag() {
        tag.block();
        when(tags.findByIdAndVehicleOwnerId(20L, 1L)).thenReturn(Optional.of(tag));

        assertThatThrownBy(() -> service.changeStatus(OWNER, 20L, TagStatus.ACTIVE))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(tag.getStatus()).isEqualTo(TagStatus.BLOCKED);
    }

    @Test
    void adminCanBlockAndUnblockAnyTag() {
        when(tags.findById(20L)).thenReturn(Optional.of(tag));
        when(tags.existsByVehicleIdAndStatusInAndIdNot(eq(10L), anyCollection(), eq(20L))).thenReturn(false);

        assertThat(service.changeStatus(ADMIN, 20L, TagStatus.BLOCKED).status()).isEqualTo(TagStatus.BLOCKED);
        assertThat(service.changeStatus(ADMIN, 20L, TagStatus.ACTIVE).status()).isEqualTo(TagStatus.ACTIVE);
    }

    @Test
    void reactivationFailsWhenAnotherTagOccupiesTheVehicle() {
        tag.deactivate();
        when(tags.findByIdAndVehicleOwnerId(20L, 1L)).thenReturn(Optional.of(tag));
        when(tags.existsByVehicleIdAndStatusInAndIdNot(eq(10L), any(Collection.class), eq(20L))).thenReturn(true);

        assertThatThrownBy(() -> service.changeStatus(OWNER, 20L, TagStatus.ACTIVE))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.VEHICLE_ALREADY_HAS_TAG);
        assertThat(tag.getStatus()).isEqualTo(TagStatus.INACTIVE);
    }

    @Test
    void tagOfAnotherOwnerIsReportedAsNotFound() {
        when(tags.findByIdAndVehicleOwnerId(20L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(OWNER, 20L))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }
}
