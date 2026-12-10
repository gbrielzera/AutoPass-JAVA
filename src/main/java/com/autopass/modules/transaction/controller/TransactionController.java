package com.autopass.modules.transaction.controller;

import com.autopass.common.response.PageResponse;
import com.autopass.modules.transaction.dto.ChargeRequest;
import com.autopass.modules.transaction.dto.ChargeResult;
import com.autopass.modules.transaction.dto.TransactionResponse;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.service.ChargeService;
import com.autopass.modules.transaction.service.TransactionQueryService;
import com.autopass.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final ChargeService chargeService;
    private final TransactionQueryService queryService;

    public TransactionController(ChargeService chargeService, TransactionQueryService queryService) {
        this.chargeService = chargeService;
        this.queryService = queryService;
    }

    /**
     * Requests a charge. 201 when approved, 422 (with the recorded transaction in the body) when
     * refused. A retry with the same {@code Idempotency-Key} returns the original outcome and the
     * header {@code Idempotent-Replayed: true}.
     */
    @PostMapping
    @PreAuthorize("hasAuthority('SCOPE_charges:write')")
    public ResponseEntity<TransactionResponse> charge(@AuthenticationPrincipal Jwt jwt,
                                                      @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
                                                      @Valid @RequestBody ChargeRequest request) {
        ChargeResult result = chargeService.charge(CurrentUser.from(jwt).id(), idempotencyKey, request);
        HttpStatus status = result.transaction().status() == TransactionStatus.APPROVED
                ? HttpStatus.CREATED : HttpStatus.UNPROCESSABLE_ENTITY;
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status);
        if (result.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(result.transaction());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('DRIVER','PARTNER','ADMIN')")
    public TransactionResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return queryService.get(CurrentUser.from(jwt), id);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('DRIVER','PARTNER','ADMIN')")
    public PageResponse<TransactionResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) Long partnerId,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @PageableDefault(size = 20) Pageable pageable) {
        return queryService.search(CurrentUser.from(jwt), partnerId, status, from, to, pageable);
    }
}
