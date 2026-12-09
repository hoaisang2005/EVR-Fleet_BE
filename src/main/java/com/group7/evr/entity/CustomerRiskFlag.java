package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

@Entity
@Table(name = "CustomerRiskFlag")
@Data
public class CustomerRiskFlag {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "FlagID")
    private Integer flagId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "CustomerID", nullable = false)
    private User customer;

    @ManyToOne
    @JoinColumn(name = "AdminID")
    private User flaggedByAdmin;

    @Column(name = "Reason", columnDefinition = "NVARCHAR(500)", nullable = false)
    private String reason;

    @Column(name = "RiskScore", nullable = false)
    private Integer riskScore;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();
}
