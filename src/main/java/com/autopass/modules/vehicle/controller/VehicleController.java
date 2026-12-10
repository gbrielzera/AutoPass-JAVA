package com.autopass.modules.vehicle.controller;

import com.autopass.modules.tag.dto.AssociateTagRequest;
import com.autopass.modules.tag.dto.TagResponse;
import com.autopass.modules.tag.service.TagService;
import com.autopass.modules.vehicle.dto.CreateVehicleRequest;
import com.autopass.modules.vehicle.dto.UpdateVehicleRequest;
import com.autopass.modules.vehicle.dto.VehicleResponse;
import com.autopass.modules.vehicle.service.VehicleService;
import com.autopass.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/vehicles")
@PreAuthorize("hasRole('DRIVER')")
public class VehicleController {

    private final VehicleService vehicleService;
    private final TagService tagService;

    public VehicleController(VehicleService vehicleService, TagService tagService) {
        this.vehicleService = vehicleService;
        this.tagService = tagService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateVehicleRequest request) {
        return vehicleService.create(CurrentUser.from(jwt).id(), request);
    }

    @GetMapping
    public List<VehicleResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return vehicleService.list(CurrentUser.from(jwt).id());
    }

    @GetMapping("/{id}")
    public VehicleResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return vehicleService.get(CurrentUser.from(jwt).id(), id);
    }

    @PutMapping("/{id}")
    public VehicleResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                  @Valid @RequestBody UpdateVehicleRequest request) {
        return vehicleService.update(CurrentUser.from(jwt).id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        vehicleService.deactivate(CurrentUser.from(jwt).id(), id);
    }

    @PostMapping("/{id}/tags")
    @ResponseStatus(HttpStatus.CREATED)
    public TagResponse associateTag(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                    @Valid @RequestBody AssociateTagRequest request) {
        return tagService.associate(CurrentUser.from(jwt).id(), id, request);
    }
}
