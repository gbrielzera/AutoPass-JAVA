package com.autopass.modules.wallet.controller;

import com.autopass.common.response.PageResponse;
import com.autopass.modules.wallet.dto.TopUpRequest;
import com.autopass.modules.wallet.dto.WalletResponse;
import com.autopass.modules.wallet.dto.WalletTransactionResponse;
import com.autopass.modules.wallet.service.WalletService;
import com.autopass.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/wallet")
@PreAuthorize("hasRole('DRIVER')")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping
    public WalletResponse wallet(@AuthenticationPrincipal Jwt jwt) {
        return walletService.getWallet(CurrentUser.from(jwt).id());
    }

    @GetMapping("/transactions")
    public PageResponse<WalletTransactionResponse> history(@AuthenticationPrincipal Jwt jwt,
                                                           @PageableDefault(size = 20) Pageable pageable) {
        return walletService.history(CurrentUser.from(jwt).id(), pageable);
    }

    @PostMapping("/top-ups")
    @ResponseStatus(HttpStatus.CREATED)
    public WalletTransactionResponse topUp(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TopUpRequest request) {
        return walletService.topUp(CurrentUser.from(jwt).id(), request.amount());
    }
}
