package com.autopass.modules.partner.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.common.response.PageResponse;
import com.autopass.modules.partner.dto.CreatePartnerRequest;
import com.autopass.modules.partner.dto.PartnerCredentialsResponse;
import com.autopass.modules.partner.dto.PartnerResponse;
import com.autopass.modules.partner.dto.UpdatePartnerRequest;
import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.partner.enums.PartnerStatus;
import com.autopass.modules.partner.repository.PartnerRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Service
public class PartnerService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final PartnerRepository partners;
    private final PasswordEncoder passwordEncoder;

    public PartnerService(PartnerRepository partners, PasswordEncoder passwordEncoder) {
        this.partners = partners;
        this.passwordEncoder = passwordEncoder;
    }

    /** Creates the partner together with its first credentials. */
    @Transactional
    public PartnerCredentialsResponse create(CreatePartnerRequest request) {
        String document = request.document().replaceAll("\\D", "");
        if (partners.existsByDocument(document)) {
            throw new BusinessException(ErrorCode.DOCUMENT_ALREADY_EXISTS);
        }
        Partner partner = new Partner(request.name().trim(), document, request.partnerType(), newClientId());
        String secret = newSecret();
        partner.issueCredentials(passwordEncoder.encode(secret));
        return PartnerCredentialsResponse.of(PartnerResponse.from(partners.save(partner)), secret);
    }

    @Transactional(readOnly = true)
    public PageResponse<PartnerResponse> list(Pageable pageable) {
        return PageResponse.of(partners.findAll(pageable), PartnerResponse::from);
    }

    @Transactional(readOnly = true)
    public PartnerResponse get(Long id) {
        return PartnerResponse.from(find(id));
    }

    @Transactional
    public PartnerResponse update(Long id, UpdatePartnerRequest request) {
        Partner partner = find(id);
        partner.update(request.name().trim(), request.partnerType());
        return PartnerResponse.from(partner);
    }

    @Transactional
    public PartnerResponse changeStatus(Long id, PartnerStatus status) {
        Partner partner = find(id);
        partner.changeStatus(status);
        return PartnerResponse.from(partner);
    }

    /** Issues a new secret; the previous secret and every token obtained with it stop working. */
    @Transactional
    public PartnerCredentialsResponse rotateCredentials(Long id) {
        Partner partner = find(id);
        String secret = newSecret();
        partner.issueCredentials(passwordEncoder.encode(secret));
        return PartnerCredentialsResponse.of(PartnerResponse.from(partner), secret);
    }

    @Transactional
    public void revokeCredentials(Long id) {
        find(id).revokeCredentials();
    }

    private Partner find(Long id) {
        return partners.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Parceiro não encontrado."));
    }

    private static String newClientId() {
        return "ptn_" + UUID.randomUUID().toString().replace("-", "");
    }

    private static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
