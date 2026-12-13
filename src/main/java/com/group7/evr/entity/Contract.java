package com.group7.evr.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.group7.evr.enums.ContractStatus;
import com.group7.evr.enums.converter.ContractStatusConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "Contract")
@Data
public class Contract {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ContractID")
    private Integer contractId;

    @ManyToOne
    @JoinColumn(name = "UserID")
    private User user;

    @ManyToOne
    @JoinColumn(name = "VehicleID")
    private Vehicle vehicle;

    @ManyToOne
    @JoinColumn(name = "StationID")
    private Station station;

    @ManyToOne
    @JoinColumn(name = "StaffID")
    private User staff;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "StartTime")
    private LocalDateTime startTime;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "EndTime")
    private LocalDateTime endTime;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm[:ss]")
    @Column(name = "ActualReturnTime")
    private LocalDateTime actualReturnTime;

    @Column(name = "TotalPrice", precision = 18, scale = 2)
    private BigDecimal totalPrice;

    @Column(name = "RenterSignature", columnDefinition = "NVARCHAR(MAX)")
    private String renterSignature;

    @Column(name = "StaffSignature", columnDefinition = "NVARCHAR(MAX)")
    private String staffSignature;

    @Column(name = "ContractImage", columnDefinition = "NVARCHAR(MAX)")
    private String contractImage;

    @Column(name = "SignedAt")
    private LocalDateTime signedAt;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "Status")
    @Convert(converter = ContractStatusConverter.class)
    private ContractStatus status = ContractStatus.PENDING;
}
