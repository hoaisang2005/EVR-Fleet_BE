package com.group7.evr.entity;

import com.group7.evr.enums.MaintenanceStatus;
import com.group7.evr.enums.converter.MaintenanceStatusConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "Maintenance")
@Data
public class Maintenance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer maintenanceId;

    @ManyToOne
    @JoinColumn(name = "VehicleID")
    private Vehicle vehicle;

    @ManyToOne
    @JoinColumn(name = "StationID")
    private Station station;

    @ManyToOne
    @JoinColumn(name = "StaffID")
    private User staff;

    @Column(columnDefinition = "NVARCHAR(255)")
    private String issueDescription;
    
    @Convert(converter = MaintenanceStatusConverter.class)
    private MaintenanceStatus status;

    private LocalDateTime scheduledAt;
    private LocalDateTime closedAt;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String remarks;

    @Column(columnDefinition = "NVARCHAR(100)")
    private String maintenanceType;

    @Column(columnDefinition = "NVARCHAR(255)")
    private String vendorName;

    private BigDecimal cost;

    private BigDecimal mileageAtMaintenance;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String photos;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String videos;

    @ManyToOne
    @JoinColumn(name = "UpdatedByID")
    private User updatedBy;
}
