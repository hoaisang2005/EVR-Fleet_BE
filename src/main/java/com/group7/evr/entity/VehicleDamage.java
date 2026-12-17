package com.group7.evr.entity;

import com.group7.evr.enums.DamageOriginType;
import com.group7.evr.enums.DamageSeverity;
import com.group7.evr.enums.DamageStatus;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Persistent damage & external-garage repair lifecycle record for a vehicle.
 * Never hard-deleted: once RESOLVED, hidden from customer active damage lists
 * while preserved permanently in vehicle, customer, and contract history.
 */
@Entity
@Table(name = "VehicleDamage")
@Data
public class VehicleDamage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer damageId;

    @Column(name = "DamageCode", columnDefinition = "NVARCHAR(50)", unique = true)
    private String damageCode;

    @ManyToOne
    @JoinColumn(name = "VehicleID", nullable = false)
    private Vehicle vehicle;

    @ManyToOne
    @JoinColumn(name = "ReportID")
    private VehicleConditionReport inspectionReport;

    @ManyToOne
    @JoinColumn(name = "CustomerID")
    private User customer;

    @ManyToOne
    @JoinColumn(name = "ContractID")
    private Contract contract;

    @ManyToOne
    @JoinColumn(name = "RecordedByID")
    private User recordedBy;

    @Enumerated(EnumType.STRING)
    private DamageOriginType originType = DamageOriginType.PRE_EXISTING;

    @Column(columnDefinition = "NVARCHAR(255)", nullable = false)
    private String location;

    @Column(columnDefinition = "NVARCHAR(MAX)", nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    private DamageSeverity severity = DamageSeverity.LOW;

    private Boolean affectsSafety = Boolean.FALSE;

    @Enumerated(EnumType.STRING)
    private DamageStatus status = DamageStatus.NEWLY_RECORDED;

    // null = pending verification / not concluded; true = confirmed customer responsibility; false = not customer's fault
    private Boolean customerResponsible;

    private LocalDateTime detectedAt = LocalDateTime.now();

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String beforePhotos; // JSON array of URLs

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String beforeVideos; // JSON array of URLs

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String notes;

    // External garage repair workflow fields (managed by Staff/Admin)
    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String repairPlan;

    private BigDecimal estimatedRepairCost;

    private LocalDateTime estimatedCompletionDate;

    @Column(columnDefinition = "NVARCHAR(255)")
    private String repairVendor;

    private LocalDateTime repairStartedAt;

    private LocalDateTime repairCompletedAt;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String repairSummary;

    private BigDecimal actualRepairCost;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String afterPhotos; // JSON array of URLs

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String afterVideos; // JSON array of URLs

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String repairNotes;

    @ManyToOne
    @JoinColumn(name = "UpdatedByID")
    private User updatedBy;

    private LocalDateTime updatedAt = LocalDateTime.now();
}
