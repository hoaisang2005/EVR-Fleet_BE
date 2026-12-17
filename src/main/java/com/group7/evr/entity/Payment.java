package com.group7.evr.entity;

import com.group7.evr.enums.PaymentMethod;
import com.group7.evr.enums.PaymentStatus;
import com.group7.evr.enums.PaymentType;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Unified Payment entity supporting Vehicle Rental Contracts (RENTAL_CONTRACT),
 * Rental Security Deposits (DEPOSIT), and Charging Station Bookings (CHARGING_BOOKING).
 */
@Entity
@Table(name = "Payment")
@Data
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "PaymentID")
    private Integer paymentId;

    @ManyToOne
    @JoinColumn(name = "ContractID")
    private Contract contract;

    @ManyToOne
    @JoinColumn(name = "BookingID")
    private Booking booking;

    @Enumerated(EnumType.STRING)
    @Column(name = "PaymentType", length = 30, nullable = false)
    private PaymentType paymentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "Method", length = 30)
    private PaymentMethod method;

    @Column(name = "Amount", precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "PaymentDate")
    private LocalDateTime paymentDate = LocalDateTime.now();

    @Column(name = "RefundDate")
    private LocalDateTime refundDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "Status", length = 30)
    private PaymentStatus status = PaymentStatus.SUCCESS;

    @Column(name = "TransactionRef", columnDefinition = "NVARCHAR(100)")
    private String transactionRef;

    @Column(name = "Notes", columnDefinition = "NVARCHAR(500)")
    private String notes;

    @Column(name = "IsDemoTransaction")
    private Boolean isDemoTransaction = Boolean.TRUE;

    @Column(name = "CreatedByUserId")
    private Integer createdByUserId;

    @Column(name = "UpdatedAt")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
