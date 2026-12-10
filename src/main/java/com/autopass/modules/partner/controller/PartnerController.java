package com.autopass.modules.partner.controller;

import com.autopass.common.response.PageResponse;
import com.autopass.modules.partner.dto.CreatePartnerRequest;
import com.autopass.modules.partner.dto.PartnerCredentialsResponse;
import com.autopass.modules.partner.dto.PartnerResponse;
import com.autopass.modules.partner.dto.UpdatePartnerRequest;
import com.autopass.modules.partner.dto.UpdatePartnerStatusRequest;
import com.autopass.modules.partner.service.PartnerService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/partners")
@PreAuthorize("hasRole('ADMIN')")
public class PartnerController {

    private final PartnerService partnerService;

    public PartnerController(PartnerService partnerService) {
        this.partnerService = partnerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartnerCredentialsResponse create(@Valid @RequestBody CreatePartnerRequest request) {
        return partnerService.create(request);
    }

    @GetMapping
    public PageResponse<PartnerResponse> list(@PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return partnerService.list(pageable);
    }

    @GetMapping("/{id}")
    public PartnerResponse get(@PathVariable Long id) {
        return partnerService.get(id);
    }

    @PutMapping("/{id}")
    public PartnerResponse update(@PathVariable Long id, @Valid @RequestBody UpdatePartnerRequest request) {
        return partnerService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public PartnerResponse changeStatus(@PathVariable Long id, @Valid @RequestBody UpdatePartnerStatusRequest request) {
        return partnerService.changeStatus(id, request.status());
    }

    @PostMapping("/{id}/credentials")
    @ResponseStatus(HttpStatus.CREATED)
    public PartnerCredentialsResponse rotateCredentials(@PathVariable Long id) {
        return partnerService.rotateCredentials(id);
    }

    @DeleteMapping("/{id}/credentials")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeCredentials(@PathVariable Long id) {
        partnerService.revokeCredentials(id);
    }
}
