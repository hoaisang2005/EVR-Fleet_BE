package com.group7.evr.entity;

import com.group7.evr.enums.TrafficFineStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "TrafficFine")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrafficFine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "FineID")
    private Integer fineId;

    @Column(name = "FineCode", length = 40, nullable = false, unique = true, columnDefinition = "NVARCHAR(40)")
    private String fineCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ContractID", nullable = false)
    private Contract contract;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "VehicleID", nullable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "CustomerID", nullable = false)
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "StaffID", nullable = false)
    private User staff;

    @Column(name = "ViolationTime", nullable = false)
    private LocalDateTime violationTime;

    @Column(name = "ViolationLocation", nullable = false, columnDefinition = "NVARCHAR(500)")
    private String violationLocation;

    @Column(name = "ViolationType", nullable = false, columnDefinition = "NVARCHAR(255)")
    private String violationType;

    @Column(name = "Authority", columnDefinition = "NVARCHAR(255)")
    private String authority;

    @Column(name = "FineAmount", precision = 18, scale = 2, nullable = false)
    private BigDecimal fineAmount;

    @Column(name = "DueDate")
    private LocalDateTime dueDate;

    @Column(name = "EvidenceImage", columnDefinition = "NVARCHAR(MAX)")
    private String evidenceImage;

    @Column(name = "Notes", columnDefinition = "NVARCHAR(MAX)")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "Status", nullable = false, length = 20)
    @ColumnDefault("'PENDING'")
    @Builder.Default
    private TrafficFineStatus status = TrafficFineStatus.PENDING;

    @Column(name = "CustomerRead", nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private Boolean customerRead = false;

    @Column(name = "PaidAt")
    private LocalDateTime paidAt;

    @Column(name = "PaymentMethod", length = 40)
    private String paymentMethod;

    @CreationTimestamp
    @Column(name = "CreatedAt", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (status == null) {
            status = TrafficFineStatus.PENDING;
        }
        if (customerRead == null) {
            customerRead = false;
        }
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
