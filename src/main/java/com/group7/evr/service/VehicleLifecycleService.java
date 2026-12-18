package com.group7.evr.service;

import com.group7.evr.entity.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface VehicleLifecycleService {

    List<String> uploadMedia(MultipartFile[] files) throws IOException;

    List<Map<String, Object>> listVehiclesLifecycle(Integer actorUserId, Integer stationId);

    Vehicle updateVehicleBaseline(Integer vehicleId, Integer actorUserId, Map<String, Object> payload);

    VehicleConditionReport recordHandoverInspection(Integer contractId, Integer staffId, Map<String, Object> payload);

    Map<String, Object> recordReturnInspectionAndProcess(Integer contractId, Integer staffId, Map<String, Object> payload);

    Map<String, Object> recordCleaning(Integer vehicleId, Integer staffId, Map<String, Object> payload);

    VehicleDamage createDamage(Integer vehicleId, Integer actorUserId, Map<String, Object> payload);

    VehicleDamage updateDamagePlan(Integer damageId, Integer actorUserId, Map<String, Object> payload);

    VehicleDamage startDamageRepair(Integer damageId, Integer actorUserId, Map<String, Object> payload);

    VehicleDamage completeDamageRepair(Integer damageId, Integer actorUserId, Map<String, Object> payload);

    List<Map<String, Object>> searchDamages(Map<String, String> filters);

    Vehicle updateMaintenanceSchedule(Integer vehicleId, Integer actorUserId, Map<String, Object> payload);

    Map<String, Object> getMaintenanceOverview(Integer actorUserId, Integer stationId);

    Maintenance createMaintenanceRecord(Integer vehicleId, Integer actorUserId, Map<String, Object> payload);

    Maintenance completeMaintenanceRecord(Integer maintenanceId, Integer actorUserId, Map<String, Object> payload);

    Map<String, Object> getVehicleHistory(Integer vehicleId);

    Map<String, Object> getCustomerHistory(Integer customerId);

    Map<String, Object> searchLifecycleRecords(Map<String, String> filters);

    Map<String, Object> getContractLifecycleForViewer(Integer contractId);

    void syncVehicleDamageStatus(Vehicle vehicle);

    Map<String, Object> dispatchVehicle(Integer vehicleId, Integer actorUserId, Integer toStationId, String reason);

    List<Map<String, Object>> getDispatchHistory(Integer vehicleId);
}
