package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Permanent history of Customer charging station violations (e.g., No-show strikes 1, 2, 3)
 * and Admin review decisions (restore privilege or permanent block of charging booking).
 */
@Entity
@Table(name = "ChargingViolationLog")
@Data
public class ChargingViolationLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ViolationID")
    private Integer violationId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "UserID", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "BookingID")
    private Booking booking;

    @Column(name = "ViolationType", columnDefinition = "NVARCHAR(50)", nullable = false)
    private String violationType; // NO_SHOW, UNCLOSED_SESSION, ADMIN_ACTION

    @Column(name = "StrikeNumber", nullable = false)
    private Integer strikeNumber;

    @Column(name = "ActionTaken", columnDefinition = "NVARCHAR(50)", nullable = false)
    private String actionTaken; // WARNING_1, WARNING_2, TEMP_SUSPENDED, ADMIN_RESTORED, ADMIN_PERMANENT_BLOCK

    @Column(name = "CountedTowardLimit", nullable = false)
    private Boolean countedTowardLimit = Boolean.TRUE;

    @Column(name = "Reason", columnDefinition = "NVARCHAR(500)")
    private String reason;

    @Column(name = "ActorUserId")
    private Integer actorUserId;

    @Column(name = "DataSource", columnDefinition = "NVARCHAR(50)")
    private String dataSource = "SYSTEM_POLICY";

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "UpdatedAt")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
