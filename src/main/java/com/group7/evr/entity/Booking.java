package com.group7.evr.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.group7.evr.enums.BookingStatus;
import com.group7.evr.enums.converter.BookingStatusConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Charging Station Booking entity.
 * Vehicle rentals go directly through Contract; Booking is dedicated to charging port reservations & sessions.
 */
@Entity
@Table(name = "Booking")
@Data
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "BookingID")
    private Integer bookingId;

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
     * Optional link to an EVR rental vehicle if customer is charging a rented vehicle.
     */
    @ManyToOne
    @JoinColumn(name = "VehicleID")
    private Vehicle vehicle;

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
    @Column(name = "ActualStartTime")
    private LocalDateTime actualStartTime;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "ActualEndTime")
    private LocalDateTime actualEndTime;

    @Column(name = "StartBattery", precision = 5, scale = 2)
    private BigDecimal startBattery;

    @Column(name = "EndBattery", precision = 5, scale = 2)
    private BigDecimal endBattery;

    @Column(name = "EnergyConsumedKwh", precision = 10, scale = 2)
    private BigDecimal energyConsumedKwh;

    @Column(name = "EstimatedPrice", precision = 18, scale = 2)
    private BigDecimal estimatedPrice;

    @Column(name = "IdleFee", precision = 18, scale = 2)
    private BigDecimal idleFee = BigDecimal.ZERO;

    @Column(name = "TotalPrice", precision = 18, scale = 2)
    private BigDecimal totalPrice;

    @Column(name = "BookingStatus")
    @Convert(converter = BookingStatusConverter.class)
    private BookingStatus bookingStatus = BookingStatus.CONFIRMED;

    @Column(name = "Notes", columnDefinition = "NVARCHAR(500)")
    private String notes;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();
}
