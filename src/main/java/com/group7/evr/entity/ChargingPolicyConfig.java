package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Configurable charging station policy stored in database (managed by Admin).
 * Eliminates hardcoded rates/thresholds and captures policy rules centrally.
 */
@Entity
@Table(name = "ChargingPolicyConfig")
@Data
public class ChargingPolicyConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "PolicyID")
    private Integer policyId;

    @Column(name = "PolicyKey", columnDefinition = "NVARCHAR(50)", unique = true, nullable = false)
    private String policyKey = "DEFAULT";

    @Column(name = "SlotHoldMinutes", nullable = false)
    private Integer slotHoldMinutes = 5;

    @Column(name = "ChargingEfficiency", precision = 5, scale = 4, nullable = false)
    private BigDecimal chargingEfficiency = new BigDecimal("0.9000");

    @Column(name = "MaxCurrentBatteryPercent", precision = 5, scale = 2, nullable = false)
    private BigDecimal maxCurrentBatteryPercent = new BigDecimal("60.00");

    @Column(name = "MaxDurationBufferMinutes", nullable = false)
    private Integer maxDurationBufferMinutes = 15;

    @Column(name = "DurationStepMinutes", nullable = false)
    private Integer durationStepMinutes = 15;

    @Column(name = "DefaultOvertimeGraceMinutes", nullable = false)
    private Integer defaultOvertimeGraceMinutes = 15;

    @Column(name = "LateArrivalGraceMinutes", nullable = false)
    private Integer lateArrivalGraceMinutes = 5;

    @Column(name = "NoShowGraceMinutes", nullable = false)
    private Integer noShowGraceMinutes = 15;

    @Column(name = "DefaultLateArrivalFeePerMinute", precision = 18, scale = 2, nullable = false)
    private BigDecimal defaultLateArrivalFeePerMinute = new BigDecimal("2000.00");

    @Column(name = "FullRefundBeforeMinutes", nullable = false)
    private Integer fullRefundBeforeMinutes = 120;

    @Column(name = "PartialRefundBeforeMinutes", nullable = false)
    private Integer partialRefundBeforeMinutes = 30;

    @Column(name = "PartialRefundRate", precision = 5, scale = 4, nullable = false)
    private BigDecimal partialRefundRate = new BigDecimal("0.5000");

    @Column(name = "ViolationSuspensionThreshold", nullable = false)
    private Integer violationSuspensionThreshold = 3;

    @Column(name = "MinDepositAmount", precision = 18, scale = 2, nullable = false)
    private BigDecimal minDepositAmount = new BigDecimal("20000.00");

    @Column(name = "MaxDepositAmount", precision = 18, scale = 2, nullable = false)
    private BigDecimal maxDepositAmount = new BigDecimal("1000000.00");

    @Column(name = "HighSocThresholdPercent", precision = 5, scale = 2, nullable = false)
    private BigDecimal highSocThresholdPercent = new BigDecimal("90.00");

    @Column(name = "HighSocAdjustmentFactor", precision = 5, scale = 4, nullable = false)
    private BigDecimal highSocAdjustmentFactor = new BigDecimal("1.1500");

    @Column(name = "MaxActiveBookingsPerCustomer", nullable = false)
    private Integer maxActiveBookingsPerCustomer = 1;

    @Column(name = "UpdatedByUserId")
    private Integer updatedByUserId;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "UpdatedAt")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
