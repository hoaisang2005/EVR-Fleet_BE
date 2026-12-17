package com.group7.evr.entity;

import com.group7.evr.enums.ReportType;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "VehicleConditionReport")
@Data
public class VehicleConditionReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer reportId;
    @ManyToOne
    @JoinColumn(name = "ContractID")
    private Contract contract;
    @ManyToOne
    @JoinColumn(name = "VehicleID")
    private Vehicle vehicle;
    @ManyToOne
    @JoinColumn(name = "StaffID")
    private User staff;
    private LocalDateTime reportTime = LocalDateTime.now();
    private BigDecimal battery;
    private BigDecimal mileage;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String exteriorNotes;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String interiorNotes;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String criticalPartsNotes;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String damageDescription;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String photos; // JSON array or comma-separated photo URLs

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String videos; // JSON array of video URLs

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String existingDamageSnapshot; // JSON array of pre-existing damage codes/IDs at report time

    @Column(columnDefinition = "NVARCHAR(50)")
    private String evidenceStatus = "CONFIRMED"; // CONFIRMED | PENDING_VERIFICATION
    
    @Enumerated(EnumType.STRING)
    @Column(name = "ReportType")
    private ReportType reportType;
}
