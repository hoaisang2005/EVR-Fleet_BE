package com.group7.evr.service;

import com.group7.evr.entity.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface StationStaffService {
    List<Vehicle> getVehiclesByStatus(Integer staffId, String status);

    VehicleConditionReport createHandoverReport(Integer staffId, Integer contractId, Integer vehicleId,
                                                BigDecimal battery, String damageDescription, MultipartFile[] photos,
                                                String reportType) throws IOException;

    List<VehicleConditionReport> getHandoverReportsByContract(Integer contractId);

    Contract signContract(Integer staffId, Integer contractId, String renterSignature, String staffSignature);

    Contract signContract(Integer staffId, Integer contractId, String renterSignature, String staffSignature,
                          String contractImage, String renterIdCardImage);

    Contract signContract(Integer staffId, Integer contractId, String renterSignature, String staffSignature,
                          String contractImage, String renterIdCardImage, String renterLicenseImage);

    User verifyCustomer(Integer staffId, Integer userId);

    Vehicle updateVehicleStatus(Integer staffId, Integer vehicleId, BigDecimal batteryLevel, BigDecimal mileage, String status);

    Feedback reportVehicleIssue(Integer staffId, Integer vehicleId, String issueDescription);

    Maintenance createMaintenance(Integer staffId, Integer vehicleId, String issue, LocalDateTime scheduledAt);

    Maintenance updateMaintenance(Integer staffId, Integer maintenanceId, String status, String remarks);

    List<Maintenance> listMaintenance(Integer staffId, String status);
}
