package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Permanent audit trail for charging registrations, sessions, payments, deposit refunds/deductions,
 * port status transitions, policy changes, and violations. Never hard-deleted.
 */
@Entity
@Table(name = "ChargingAuditLog")
@Data
public class ChargingAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "AuditID")
    private Integer auditId;

    @Column(name = "EntityType", columnDefinition = "NVARCHAR(50)", nullable = false)
    private String entityType; // BOOKING, SESSION, PAYMENT, DEPOSIT, PORT, POLICY, VIOLATION

    @Column(name = "EntityId", nullable = false)
    private Integer entityId;

    @Column(name = "Action", columnDefinition = "NVARCHAR(100)", nullable = false)
    private String action;

    @Column(name = "ActorUserId")
    private Integer actorUserId;

    @Column(name = "ActorRole", columnDefinition = "NVARCHAR(30)")
    private String actorRole;

    @Column(name = "DataSource", columnDefinition = "NVARCHAR(50)")
    private String dataSource = "DEMO_SYSTEM";

    @Column(name = "Reason", columnDefinition = "NVARCHAR(500)")
    private String reason;

    @Column(name = "BeforeSnapshot", columnDefinition = "NVARCHAR(MAX)")
    private String beforeSnapshot;

    @Column(name = "AfterSnapshot", columnDefinition = "NVARCHAR(MAX)")
    private String afterSnapshot;

    @Column(name = "CreatedAt", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "UpdatedAt", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
