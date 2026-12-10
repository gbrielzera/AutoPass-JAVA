package com.autopass.modules.partner.entity;

import com.autopass.modules.partner.enums.PartnerStatus;
import com.autopass.modules.partner.enums.PartnerType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "partners")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Partner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 14, updatable = false)
    private String document;

    @Enumerated(EnumType.STRING)
    @Column(name = "partner_type", nullable = false, length = 20)
    private PartnerType partnerType;

    @Column(name = "client_id", nullable = false, length = 40, updatable = false)
    private String clientId;

    @Column(name = "client_secret_hash", length = 100)
    private String clientSecretHash;

    @Column(name = "credential_version", nullable = false)
    private int credentialVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PartnerStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Partner(String name, String document, PartnerType partnerType, String clientId) {
        this.name = name;
        this.document = document;
        this.partnerType = partnerType;
        this.clientId = clientId;
        this.status = PartnerStatus.ACTIVE;
    }

    public boolean isActive() {
        return status == PartnerStatus.ACTIVE;
    }

    public boolean hasCredentials() {
        return clientSecretHash != null;
    }

    public void update(String name, PartnerType partnerType) {
        this.name = name;
        this.partnerType = partnerType;
    }

    public void changeStatus(PartnerStatus status) {
        this.status = status;
    }

    /** Installs a new secret and invalidates every access token issued with the previous one. */
    public void issueCredentials(String secretHash) {
        this.clientSecretHash = secretHash;
        this.credentialVersion++;
    }

    /** Removes the secret and invalidates every access token already issued. */
    public void revokeCredentials() {
        this.clientSecretHash = null;
        this.credentialVersion++;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
