package com.autopass.modules.vehicle.entity;

import com.autopass.modules.user.entity.User;
import com.autopass.modules.vehicle.enums.VehicleStatus;
import com.autopass.modules.vehicle.enums.VehicleType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "vehicles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @Column(nullable = false, length = 8, updatable = false)
    private String plate;

    @Column(nullable = false, length = 80)
    private String model;

    @Column(nullable = false, length = 80)
    private String brand;

    @Column(nullable = false, length = 40)
    private String color;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false, length = 20)
    private VehicleType vehicleType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VehicleStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Vehicle(User owner, String plate, String model, String brand, String color, VehicleType vehicleType) {
        this.owner = owner;
        this.plate = plate;
        this.model = model;
        this.brand = brand;
        this.color = color;
        this.vehicleType = vehicleType;
        this.status = VehicleStatus.ACTIVE;
    }

    public boolean isActive() {
        return status == VehicleStatus.ACTIVE;
    }

    public void update(String model, String brand, String color, VehicleType vehicleType) {
        this.model = model;
        this.brand = brand;
        this.color = color;
        this.vehicleType = vehicleType;
    }

    public void deactivate() {
        this.status = VehicleStatus.INACTIVE;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
