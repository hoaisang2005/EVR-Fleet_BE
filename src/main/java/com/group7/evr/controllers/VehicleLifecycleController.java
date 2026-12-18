package com.group7.evr.controllers;

import com.group7.evr.entity.Maintenance;
import com.group7.evr.entity.Vehicle;
import com.group7.evr.entity.VehicleConditionReport;
import com.group7.evr.entity.VehicleDamage;
import com.group7.evr.service.VehicleLifecycleService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Unified Vehicle Lifecycle Operations Controller (protected for STAFF & ADMIN by JwtAuthFilter on /api/staff/**).
 */
@RestController
@RequestMapping("/api/staff/lifecycle")
@RequiredArgsConstructor
public class VehicleLifecycleController {

    private final VehicleLifecycleService lifecycleService;

    private Integer resolveActorId(Integer explicitActorId, HttpServletRequest request) {
        if (explicitActorId != null) return explicitActorId;
        Object attr = request.getAttribute("authenticatedUserId");
        if (attr != null) {
            try {
                return Integer.valueOf(attr.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    @PostMapping("/media/upload")
    public ResponseEntity<Map<String, Object>> uploadMedia(@RequestParam("files") MultipartFile[] files) throws IOException {
        List<String> urls = lifecycleService.uploadMedia(files);
        return ResponseEntity.ok(Map.of("urls", urls));
    }

    @GetMapping("/vehicles")
    public ResponseEntity<List<Map<String, Object>>> listVehicles(
            @RequestParam(required = false) Integer staffId,
            @RequestParam(required = false) Integer stationId,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.listVehiclesLifecycle(resolveActorId(staffId, request), stationId));
    }

    @PutMapping("/vehicles/{vehicleId}/profile")
    public ResponseEntity<Vehicle> updateVehicleBaseline(
            @PathVariable Integer vehicleId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.updateVehicleBaseline(vehicleId, resolveActorId(staffId, request), payload));
    }

    @PostMapping("/contracts/{contractId}/handover")
    public ResponseEntity<VehicleConditionReport> recordHandover(
            @PathVariable Integer contractId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.recordHandoverInspection(contractId, resolveActorId(staffId, request), payload));
    }

    @PostMapping("/contracts/{contractId}/return-inspection")
    public ResponseEntity<Map<String, Object>> recordReturnInspection(
            @PathVariable Integer contractId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.recordReturnInspectionAndProcess(contractId, resolveActorId(staffId, request), payload));
    }

    @PostMapping("/vehicles/{vehicleId}/cleaning")
    public ResponseEntity<Map<String, Object>> recordCleaning(
            @PathVariable Integer vehicleId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.recordCleaning(vehicleId, resolveActorId(staffId, request), payload));
    }

    @PostMapping("/vehicles/{vehicleId}/damages")
    public ResponseEntity<VehicleDamage> createDamage(
            @PathVariable Integer vehicleId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.createDamage(vehicleId, resolveActorId(staffId, request), payload));
    }

    @GetMapping("/damages")
    public ResponseEntity<List<Map<String, Object>>> searchDamages(@RequestParam Map<String, String> filters) {
        return ResponseEntity.ok(lifecycleService.searchDamages(filters));
    }

    @PutMapping("/damages/{damageId}/plan")
    public ResponseEntity<VehicleDamage> updateDamagePlan(
            @PathVariable Integer damageId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.updateDamagePlan(damageId, resolveActorId(staffId, request), payload));
    }

    @PutMapping("/damages/{damageId}/repair-start")
    public ResponseEntity<VehicleDamage> startDamageRepair(
            @PathVariable Integer damageId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.startDamageRepair(damageId, resolveActorId(staffId, request), payload));
    }

    @PutMapping("/damages/{damageId}/repair-complete")
    public ResponseEntity<VehicleDamage> completeDamageRepair(
            @PathVariable Integer damageId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.completeDamageRepair(damageId, resolveActorId(staffId, request), payload));
    }

    @PutMapping("/vehicles/{vehicleId}/maintenance-schedule")
    public ResponseEntity<Vehicle> updateMaintenanceSchedule(
            @PathVariable Integer vehicleId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.updateMaintenanceSchedule(vehicleId, resolveActorId(staffId, request), payload));
    }

    @GetMapping("/maintenance/overview")
    public ResponseEntity<Map<String, Object>> getMaintenanceOverview(
            @RequestParam(required = false) Integer staffId,
            @RequestParam(required = false) Integer stationId,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.getMaintenanceOverview(resolveActorId(staffId, request), stationId));
    }

    @PostMapping("/vehicles/{vehicleId}/maintenance")
    public ResponseEntity<Maintenance> createMaintenanceRecord(
            @PathVariable Integer vehicleId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.createMaintenanceRecord(vehicleId, resolveActorId(staffId, request), payload));
    }

    @PutMapping("/maintenance/{maintenanceId}/complete")
    public ResponseEntity<Maintenance> completeMaintenanceRecord(
            @PathVariable Integer maintenanceId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(lifecycleService.completeMaintenanceRecord(maintenanceId, resolveActorId(staffId, request), payload));
    }

    @GetMapping("/vehicles/{vehicleId}/history")
    public ResponseEntity<Map<String, Object>> getVehicleHistory(@PathVariable Integer vehicleId) {
        return ResponseEntity.ok(lifecycleService.getVehicleHistory(vehicleId));
    }

    @GetMapping("/customers/{customerId}/history")
    public ResponseEntity<Map<String, Object>> getCustomerHistory(@PathVariable Integer customerId) {
        return ResponseEntity.ok(lifecycleService.getCustomerHistory(customerId));
    }

    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> searchLifecycle(@RequestParam Map<String, String> filters) {
        return ResponseEntity.ok(lifecycleService.searchLifecycleRecords(filters));
    }

    @GetMapping("/dispatches")
    public ResponseEntity<List<Map<String, Object>>> getDispatchHistory(
            @RequestParam(required = false) Integer vehicleId
    ) {
        return ResponseEntity.ok(lifecycleService.getDispatchHistory(vehicleId));
    }

    @PostMapping("/vehicles/{vehicleId}/dispatch")
    public ResponseEntity<Map<String, Object>> dispatchVehicle(
            @PathVariable Integer vehicleId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request
    ) {
        Integer toStationId = payload != null && payload.get("toStationId") != null
                ? Integer.valueOf(payload.get("toStationId").toString())
                : null;
        String reason = payload != null && payload.get("reason") != null
                ? payload.get("reason").toString()
                : null;
        return ResponseEntity.ok(lifecycleService.dispatchVehicle(vehicleId, resolveActorId(staffId, request), toStationId, reason));
    }
}
