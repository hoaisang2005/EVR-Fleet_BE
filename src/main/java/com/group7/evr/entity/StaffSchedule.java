package com.group7.evr.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

@Entity
@Table(name = "StaffSchedule")
@Data
public class StaffSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ScheduleID")
    private Integer scheduleId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "StaffID", nullable = false)
    private User staff;

    @ManyToOne(optional = false)
    @JoinColumn(name = "StationID", nullable = false)
    private Station station;

    @Column(name = "ShiftStart", nullable = false)
    private LocalDateTime shiftStart;

    @Column(name = "ShiftEnd", nullable = false)
    private LocalDateTime shiftEnd;

    @Column(name = "ShiftType", columnDefinition = "NVARCHAR(50)", nullable = false)
    private String shiftType;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();
}
