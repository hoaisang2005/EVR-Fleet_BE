package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Mandatory post-return cleaning record for a vehicle (independent of maintenance/repair).
 */
@Entity
@Table(name = "VehicleCleaningLog")
@Data
public class VehicleCleaningLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer cleaningId;

    @ManyToOne
    @JoinColumn(name = "VehicleID", nullable = false)
    private Vehicle vehicle;

    @ManyToOne
    @JoinColumn(name = "ContractID")
    private Contract contract;

    @ManyToOne
    @JoinColumn(name = "StaffID")
    private User staff;

    private Boolean cleanedExterior = Boolean.TRUE;
    private Boolean cleanedInterior = Boolean.TRUE;
    private Boolean vacuumed = Boolean.TRUE;
    private Boolean wipedSeatsAndDashboard = Boolean.TRUE;
    private Boolean cleanedTrunk = Boolean.TRUE;
    private Boolean checkedAccessories = Boolean.TRUE;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String notes;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String photos; // JSON array of after-cleaning photo URLs

    @Column(columnDefinition = "NVARCHAR(50)")
    private String status = "COMPLETED"; // IN_PROGRESS | COMPLETED

    private LocalDateTime cleanedAt = LocalDateTime.now();
}
