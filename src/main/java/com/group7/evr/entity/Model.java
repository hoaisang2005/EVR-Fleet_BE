package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;

@Entity
@Table(name = "Model")
@Data
public class Model {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer modelId;
    @Column(columnDefinition = "NVARCHAR(255)")
    private String brand;
    @Column(columnDefinition = "NVARCHAR(255)")
    private String modelName;
    @Column(columnDefinition = "NVARCHAR(255)")
    private String vehicleType;
    private BigDecimal basePrice;
    @Column(columnDefinition = "NVARCHAR(255)")
    private String features;
    @Column(columnDefinition = "NVARCHAR(255)")
    private String imageUrl;

    @Column(name = "BatteryCapacityKwh", precision = 8, scale = 2)
    private BigDecimal batteryCapacityKwh = new BigDecimal("60.00");

    @Column(name = "SupportedConnectorTypes", columnDefinition = "NVARCHAR(100)")
    private String supportedConnectorTypes = "TYPE_2,CCS2";

    @Column(name = "MaxAcPowerKw", precision = 6, scale = 2)
    private BigDecimal maxAcPowerKw = new BigDecimal("11.00");

    @Column(name = "MaxDcPowerKw", precision = 6, scale = 2)
    private BigDecimal maxDcPowerKw = new BigDecimal("60.00");
}
