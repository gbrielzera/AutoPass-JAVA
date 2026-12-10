package com.autopass.modules.partner.repository;

import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.partner.enums.PartnerStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PartnerRepository extends JpaRepository<Partner, Long> {

    Optional<Partner> findByClientId(String clientId);

    boolean existsByDocument(String document);

    /** Used to validate partner access tokens on every request. */
    boolean existsByIdAndStatusAndCredentialVersion(Long id, PartnerStatus status, int credentialVersion);
}
