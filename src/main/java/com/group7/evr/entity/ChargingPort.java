package com.group7.evr.entity;

import com.group7.evr.enums.ChargerType;
import com.group7.evr.enums.ChargingPortStatus;
import com.group7.evr.enums.ConnectorType;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "ChargingPort",
        uniqueConstraints = @UniqueConstraint(name = "UK_ChargingPort_Station_Code", columnNames = {"StationID", "PortCode"})
)
@Data
public class ChargingPort {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "PortID")
    private Integer portId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "StationID", nullable = false)
    private Station station;

    @Column(name = "PortCode", columnDefinition = "NVARCHAR(50)", nullable = false)
    private String portCode;

    @Column(name = "PortName", columnDefinition = "NVARCHAR(120)")
    private String portName;

    @Enumerated(EnumType.STRING)
    @Column(name = "ChargerType", length = 30, nullable = false)
    private ChargerType chargerType = ChargerType.DC_FAST;

    @Enumerated(EnumType.STRING)
    @Column(name = "ConnectorType", length = 30, nullable = false)
    private ConnectorType connectorType = ConnectorType.CCS2;

    @Column(name = "MaxPowerKw", precision = 6, scale = 2, nullable = false)
    private BigDecimal maxPowerKw = new BigDecimal("60.00");

    @Column(name = "HourlyRate", precision = 18, scale = 2, nullable = false)
    private BigDecimal hourlyRate = new BigDecimal("30000.00");

    @Column(name = "PricePerKwh", precision = 18, scale = 2, nullable = false)
    private BigDecimal pricePerKwh = new BigDecimal("3858.00");

    @Column(name = "IdleFeePerMinute", precision = 18, scale = 2, nullable = false)
    private BigDecimal idleFeePerMinute = new BigDecimal("2000.00");

    @Column(name = "DepositAmount", precision = 18, scale = 2, nullable = false)
    private BigDecimal depositAmount = new BigDecimal("100000.00");

    @Column(name = "OvertimeGraceMinutes", nullable = false)
    private Integer overtimeGraceMinutes = 15;

    @Column(name = "LateArrivalFeePerMinute", precision = 18, scale = 2)
    private BigDecimal lateArrivalFeePerMinute = new BigDecimal("2000.00");

    @Enumerated(EnumType.STRING)
    @Column(name = "Status", length = 30, nullable = false)
    private ChargingPortStatus status = ChargingPortStatus.AVAILABLE;

    @Column(name = "Notes", columnDefinition = "NVARCHAR(500)")
    private String notes;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "UpdatedAt")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
