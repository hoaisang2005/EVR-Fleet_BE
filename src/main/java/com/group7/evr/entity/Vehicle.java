package com.group7.evr.entity;

import com.group7.evr.enums.MaintenanceCycleType;
import com.group7.evr.enums.VehicleDamageStatus;
import com.group7.evr.enums.VehicleStatus;
import com.group7.evr.enums.converter.VehicleStatusConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.sql.Date;

@Entity
@Table(name = "Vehicle")
@Data
public class Vehicle {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer vehicleId;
    @ManyToOne
    @JoinColumn(name = "ModelID")
    private Model model;
    @ManyToOne
    @JoinColumn(name = "StationID")
    private Station station;
    @Column(columnDefinition = "NVARCHAR(255)")
    private String plateNumber;
    private BigDecimal batteryLevel;
    private BigDecimal mileage;
    @Convert(converter = VehicleStatusConverter.class)
    private VehicleStatus status = VehicleStatus.AVAILABLE;

    @Enumerated(EnumType.STRING)
    private VehicleDamageStatus damageStatus = VehicleDamageStatus.NO_DAMAGE;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String overallConditionNotes;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String galleryMedia; // JSON array of image/video URLs

    private Date lastMaintenanceDate;

    private BigDecimal lastMaintenanceMileage;

    @Enumerated(EnumType.STRING)
    private MaintenanceCycleType maintenanceCycleType = MaintenanceCycleType.EVERY_6_MONTHS;

    private Integer maintenanceIntervalDays;

    private BigDecimal maintenanceIntervalKm;

    private Date nextMaintenanceDate;

    private BigDecimal nextMaintenanceMileage;

    private Boolean requiresPostReturnInspection = Boolean.FALSE;

    private Boolean requiresCleaning = Boolean.FALSE;
}

