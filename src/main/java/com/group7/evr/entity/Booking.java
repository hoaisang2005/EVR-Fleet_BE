package com.group7.evr.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.group7.evr.enums.BookingStatus;
import com.group7.evr.enums.ChargingPaymentStatus;
import com.group7.evr.enums.ChargingSessionStatus;
import com.group7.evr.enums.converter.BookingStatusConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Charging Station Registration & Session entity (reusing Booking table).
 * Separates Registration Status (bookingStatus), Charging Session Status (sessionStatus),
 * and Payment/Deposit Status (paymentStatus), with full pricing snapshot and independent fee breakdown.
 */
@Entity
@Table(name = "Booking")
@Data
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "BookingID")
    private Integer bookingId;

    @Column(name = "RegistrationCode", columnDefinition = "NVARCHAR(60)", unique = true)
    private String registrationCode;

    @Column(name = "QrCodeToken", columnDefinition = "NVARCHAR(120)", unique = true)
    private String qrCodeToken;

    @Column(name = "QrUsed")
    private Boolean qrUsed = Boolean.FALSE;

    @ManyToOne
    @JoinColumn(name = "UserID", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "StationID", nullable = false)
    private Station station;

    @ManyToOne
    @JoinColumn(name = "PortID", nullable = false)
    private ChargingPort port;

    /**
     * Link to EVR rental vehicle and active rental contract.
     */
    @ManyToOne
    @JoinColumn(name = "VehicleID")
    private Vehicle vehicle;

    @ManyToOne
    @JoinColumn(name = "ContractID")
    private Contract contract;

    @ManyToOne
    @JoinColumn(name = "StaffID")
    private User staff;

    @Column(name = "VehiclePlate", columnDefinition = "NVARCHAR(50)", nullable = false)
    private String vehiclePlate;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "StartTime", nullable = false)
    private LocalDateTime startTime;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "EndTime", nullable = false)
    private LocalDateTime endTime;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "HoldExpiresAt")
    private LocalDateTime holdExpiresAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "CheckedInAt")
    private LocalDateTime checkedInAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "ActualStartTime")
    private LocalDateTime actualStartTime;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "ActualEndTime")
    private LocalDateTime actualEndTime;

    // Battery inputs & estimates
    @Column(name = "CurrentBatteryPercent", precision = 5, scale = 2)
    private BigDecimal currentBatteryPercent;

    @Column(name = "TargetBatteryPercent", precision = 5, scale = 2)
    private BigDecimal targetBatteryPercent;

    @Column(name = "StartBattery", precision = 5, scale = 2)
    private BigDecimal startBattery;

    @Column(name = "EndBattery", precision = 5, scale = 2)
    private BigDecimal endBattery;

    @Column(name = "EstimatedEnergyKwh", precision = 10, scale = 2)
    private BigDecimal estimatedEnergyKwh;

    @Column(name = "EnergyConsumedKwh", precision = 10, scale = 2)
    private BigDecimal energyConsumedKwh;

    @Column(name = "EnergyIsEstimated")
    private Boolean energyIsEstimated = Boolean.TRUE;

    @Column(name = "EffectivePowerKw", precision = 6, scale = 2)
    private BigDecimal effectivePowerKw;

    @Column(name = "EstimatedChargingMinutes")
    private Integer estimatedChargingMinutes;

    @Column(name = "BookedDurationMinutes")
    private Integer bookedDurationMinutes;

    @Column(name = "ActualDurationMinutes")
    private Integer actualDurationMinutes;

    @Column(name = "ExtendedMinutes")
    private Integer extendedMinutes = 0;

    @Column(name = "LateMinutes")
    private Integer lateMinutes = 0;

    @Column(name = "OverstayMinutes")
    private Integer overstayMinutes = 0;

    @Column(name = "HighSocWarning")
    private Boolean highSocWarning = Boolean.FALSE;

    // Pricing & policy snapshot captured at registration time (immune to future admin price updates)
    @Column(name = "SnapshotHourlyRate", precision = 18, scale = 2)
    private BigDecimal snapshotHourlyRate;

    @Column(name = "SnapshotPricePerKwh", precision = 18, scale = 2)
    private BigDecimal snapshotPricePerKwh;

    @Column(name = "SnapshotIdleFeePerMinute", precision = 18, scale = 2)
    private BigDecimal snapshotIdleFeePerMinute;

    @Column(name = "SnapshotDepositAmount", precision = 18, scale = 2)
    private BigDecimal snapshotDepositAmount;

    @Column(name = "SnapshotLateFeePerMinute", precision = 18, scale = 2)
    private BigDecimal snapshotLateFeePerMinute;

    @Column(name = "SnapshotOvertimeGraceMinutes")
    private Integer snapshotOvertimeGraceMinutes;

    @Column(name = "SnapshotEfficiency", precision = 5, scale = 4)
    private BigDecimal snapshotEfficiency;

    // Independent financial components (never merged into one opaque value)
    @Column(name = "EstimatedPrice", precision = 18, scale = 2)
    private BigDecimal estimatedPrice;

    @Column(name = "SlotFee", precision = 18, scale = 2)
    private BigDecimal slotFee = BigDecimal.ZERO;

    @Column(name = "EstimatedEnergyFee", precision = 18, scale = 2)
    private BigDecimal estimatedEnergyFee = BigDecimal.ZERO;

    @Column(name = "ActualEnergyFee", precision = 18, scale = 2)
    private BigDecimal actualEnergyFee = BigDecimal.ZERO;

    @Column(name = "DepositAmount", precision = 18, scale = 2)
    private BigDecimal depositAmount = BigDecimal.ZERO;

    @Column(name = "LateArrivalDeduction", precision = 18, scale = 2)
    private BigDecimal lateArrivalDeduction = BigDecimal.ZERO;

    @Column(name = "IdleFee", precision = 18, scale = 2)
    private BigDecimal idleFee = BigDecimal.ZERO;

    @Column(name = "DepositForfeitedAmount", precision = 18, scale = 2)
    private BigDecimal depositForfeitedAmount = BigDecimal.ZERO;

    @Column(name = "PrepaidTotal", precision = 18, scale = 2)
    private BigDecimal prepaidTotal = BigDecimal.ZERO;

    @Column(name = "RefundAmount", precision = 18, scale = 2)
    private BigDecimal refundAmount = BigDecimal.ZERO;

    @Column(name = "AdditionalDueAmount", precision = 18, scale = 2)
    private BigDecimal additionalDueAmount = BigDecimal.ZERO;

    @Column(name = "TotalPrice", precision = 18, scale = 2)
    private BigDecimal totalPrice;

    // 3 Independent Status Groups (Section XIV)
    @Column(name = "BookingStatus")
    @Convert(converter = BookingStatusConverter.class)
    private BookingStatus bookingStatus = BookingStatus.CONFIRMED;

    @Enumerated(EnumType.STRING)
    @Column(name = "SessionStatus", length = 30)
    private ChargingSessionStatus sessionStatus = ChargingSessionStatus.NOT_STARTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "PaymentStatus", length = 30)
    private ChargingPaymentStatus paymentStatus = ChargingPaymentStatus.PENDING;

    // Evidence & anomaly tracking
    @Column(name = "PreChargeEvidenceImages", columnDefinition = "NVARCHAR(MAX)")
    private String preChargeEvidenceImages;

    @Column(name = "PreChargeEvidenceVideos", columnDefinition = "NVARCHAR(MAX)")
    private String preChargeEvidenceVideos;

    @Column(name = "PreChargeNotes", columnDefinition = "NVARCHAR(500)")
    private String preChargeNotes;

    @Column(name = "PostChargeEvidenceImages", columnDefinition = "NVARCHAR(MAX)")
    private String postChargeEvidenceImages;

    @Column(name = "PostChargeEvidenceVideos", columnDefinition = "NVARCHAR(MAX)")
    private String postChargeEvidenceVideos;

    @Column(name = "PostChargeNotes", columnDefinition = "NVARCHAR(500)")
    private String postChargeNotes;

    @Column(name = "AbnormalBatteryFlag")
    private Boolean abnormalBatteryFlag = Boolean.FALSE;

    @Column(name = "AbnormalBatteryReason", columnDefinition = "NVARCHAR(500)")
    private String abnormalBatteryReason;

    // Cancellation & metadata
    @Column(name = "CancelReason", columnDefinition = "NVARCHAR(500)")
    private String cancelReason;

    @Column(name = "CancelledBy", columnDefinition = "NVARCHAR(100)")
    private String cancelledBy;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "CancelledAt")
    private LocalDateTime cancelledAt;

    @Column(name = "Notes", columnDefinition = "NVARCHAR(500)")
    private String notes;

    @Column(name = "DataSource", columnDefinition = "NVARCHAR(50)")
    private String dataSource = "DEMO_USER_INPUT";

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "UpdatedAt")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
