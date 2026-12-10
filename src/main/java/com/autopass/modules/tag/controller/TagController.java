package com.autopass.modules.tag.controller;

import com.autopass.modules.tag.dto.TagResponse;
import com.autopass.modules.tag.dto.UpdateTagStatusRequest;
import com.autopass.modules.tag.service.TagService;
import com.autopass.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tags")
@PreAuthorize("hasAnyRole('DRIVER','ADMIN')")
public class TagController {

    private final TagService tagService;

    public TagController(TagService tagService) {
        this.tagService = tagService;
    }

    @GetMapping("/{id}")
    public TagResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return tagService.get(CurrentUser.from(jwt), id);
    }

    @PatchMapping("/{id}/status")
    public TagResponse updateStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                    @Valid @RequestBody UpdateTagStatusRequest request) {
        return tagService.changeStatus(CurrentUser.from(jwt), id, request.status());
    }
}
