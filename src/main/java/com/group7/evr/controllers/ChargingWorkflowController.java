package com.group7.evr.controllers;

import com.group7.evr.entity.ChargingAuditLog;
import com.group7.evr.entity.ChargingPolicyConfig;
import com.group7.evr.service.ChargingWorkflowService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * REST Controller for the full EV Charging Station Registration, Session, Reconciliation,
 * Staff Monitoring, and Admin Policy/Violation Management workflow.
 * Strictly uses existing 3 roles (CUSTOMER, STAFF, ADMIN) via JwtAuthFilter.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChargingWorkflowController {

    private final ChargingWorkflowService chargingWorkflowService;

    // ==================== PUBLIC / SHARED POLICY & AVAILABILITY ====================

    @GetMapping("/charging/policy")
    public ResponseEntity<ChargingPolicyConfig> getPolicy() {
        return ResponseEntity.ok(chargingWorkflowService.getActivePolicy());
    }

    @GetMapping("/charging/stations/{stationId}/ports-availability")
    public ResponseEntity<List<Map<String, Object>>> getStationPortsAvailability(
            @PathVariable Integer stationId,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime) {
        return ResponseEntity.ok(chargingWorkflowService.getStationPortsWithAvailability(
                stationId, parseDateTime(startTime), parseDateTime(endTime)));
    }

    // ==================== CUSTOMER CHARGING REGISTRATION & SESSION ====================

    @GetMapping("/charging/eligible-vehicles")
    public ResponseEntity<Map<String, Object>> getEligibleVehicles(
            @RequestParam(required = false) Integer userId,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveCustomerUserId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.getEligibleVehiclesForCustomer(effectiveUserId));
    }

    @PostMapping("/charging/estimate")
    public ResponseEntity<Map<String, Object>> estimateCharging(
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveCustomerUserId(userId, request);
        Integer contractId = toIntObj(body.get("contractId"));
        Integer portId = toIntObj(body.get("portId"));
        BigDecimal currentBattery = toDecimal(body.get("currentBatteryPercent"));
        BigDecimal targetBattery = toDecimal(body.get("targetBatteryPercent"));
        Integer durationMinutes = toIntObj(body.get("durationMinutes"));
        Boolean externalVehicle = body.get("externalVehicle") != null
                && Boolean.parseBoolean(body.get("externalVehicle").toString());
        BigDecimal externalBatteryCapacityKwh = toDecimal(body.get("externalBatteryCapacityKwh"));
        return ResponseEntity.ok(chargingWorkflowService.estimateCharging(
                effectiveUserId, contractId, portId, currentBattery, targetBattery, durationMinutes,
                externalVehicle, externalBatteryCapacityKwh));
    }

    @PostMapping("/charging/registrations")
    public ResponseEntity<Map<String, Object>> createRegistration(
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveCustomerUserId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.createRegistration(effectiveUserId, payload));
    }

    @PostMapping("/charging/registrations/{bookingId}/pay")
    public ResponseEntity<Map<String, Object>> payRegistration(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer userId,
            @RequestBody(required = false) Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.processDemoPayment(bookingId, effectiveUserId, payload));
    }

    @PostMapping("/charging/check-in")
    public ResponseEntity<Map<String, Object>> checkIn(
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveCustomerUserId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.checkIn(effectiveUserId, payload));
    }

    @PostMapping("/charging/registrations/{bookingId}/start")
    public ResponseEntity<Map<String, Object>> startSession(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer userId,
            @RequestBody(required = false) Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.startSession(bookingId, effectiveUserId, payload));
    }

    @PostMapping("/charging/registrations/{bookingId}/extend")
    public ResponseEntity<Map<String, Object>> extendSession(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId, request);
        Integer additionalMinutes = toIntObj(payload.get("additionalMinutes"));
        return ResponseEntity.ok(chargingWorkflowService.extendSession(bookingId, effectiveUserId, additionalMinutes));
    }

    @PostMapping("/charging/registrations/{bookingId}/end")
    public ResponseEntity<Map<String, Object>> endSession(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.endSession(bookingId, effectiveUserId, payload));
    }

    @PostMapping("/charging/registrations/{bookingId}/cancel")
    public ResponseEntity<Map<String, Object>> cancelRegistration(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId, request);
        String reason = payload != null && payload.get("reason") != null ? payload.get("reason").toString() : "";
        return ResponseEntity.ok(chargingWorkflowService.cancelRegistration(bookingId, effectiveUserId, reason));
    }

    @GetMapping("/charging/registrations/{bookingId}")
    public ResponseEntity<Map<String, Object>> getRegistrationDetail(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer userId,
            HttpServletRequest request) {
        Integer requesterId = resolveActorId(userId, request);
        String role = getAuthRole(request);
        return ResponseEntity.ok(chargingWorkflowService.getRegistrationDetail(bookingId, requesterId, role));
    }

    @GetMapping("/charging/history/customer")
    public ResponseEntity<Map<String, Object>> getCustomerHistory(
            @RequestParam(required = false) Integer userId,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveCustomerUserId(userId, request);
        return ResponseEntity.ok(chargingWorkflowService.getCustomerChargingHistory(effectiveUserId));
    }

    @GetMapping("/charging/vehicles/{vehicleId}/history")
    public ResponseEntity<Map<String, Object>> getVehicleHistory(@PathVariable Integer vehicleId) {
        return ResponseEntity.ok(chargingWorkflowService.getVehicleChargingHistory(vehicleId));
    }

    @GetMapping("/charging/stations/{stationId}/history")
    public ResponseEntity<Map<String, Object>> getStationHistory(@PathVariable Integer stationId) {
        return ResponseEntity.ok(chargingWorkflowService.getStationChargingHistory(stationId));
    }

    // ==================== STAFF MONITORING & EXCEPTION HANDLING ====================

    @GetMapping("/staff/charging/monitor")
    public ResponseEntity<Map<String, Object>> getStaffMonitor(
            @RequestParam(required = false) Integer staffId,
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) String status,
            HttpServletRequest request) {
        Integer effectiveStaffId = resolveActorId(staffId, request);
        return ResponseEntity.ok(chargingWorkflowService.getStaffMonitoringOverview(effectiveStaffId, stationId, status));
    }

    @PostMapping("/staff/charging/registrations/{bookingId}/no-show")
    public ResponseEntity<Map<String, Object>> processNoShow(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody(required = false) Map<String, Object> payload,
            HttpServletRequest request) {
        Integer actorId = resolveActorId(staffId, request);
        String reason = payload != null && payload.get("reason") != null ? payload.get("reason").toString() : null;
        LocalDateTime simNow = payload != null && payload.get("simulatedNow") != null
                ? parseDateTime(payload.get("simulatedNow").toString()) : null;
        return ResponseEntity.ok(chargingWorkflowService.processNoShow(bookingId, actorId, reason, simNow));
    }

    @PostMapping("/staff/charging/registrations/{bookingId}/close-unclosed")
    public ResponseEntity<Map<String, Object>> closeUnclosedSession(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer staffId,
            @RequestBody(required = false) Map<String, Object> payload,
            HttpServletRequest request) {
        Integer actorId = resolveActorId(staffId, request);
        return ResponseEntity.ok(chargingWorkflowService.handleUnclosedSession(bookingId, actorId, payload));
    }

    @PostMapping("/staff/charging/expire-holds")
    public ResponseEntity<Map<String, Object>> expireStaleHolds() {
        int count = chargingWorkflowService.expireStaleHolds();
        return ResponseEntity.ok(Map.of("expiredCount", count));
    }

    // ==================== ADMIN POLICY, VIOLATIONS, EXCEPTION REFUNDS & AUDIT ====================

    @PutMapping("/admin/charging/policy")
    public ResponseEntity<ChargingPolicyConfig> updatePolicy(
            @RequestParam(required = false) Integer adminId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveAdminId = resolveActorId(adminId, request);
        return ResponseEntity.ok(chargingWorkflowService.updatePolicy(effectiveAdminId, payload));
    }

    @GetMapping("/admin/charging/violations")
    public ResponseEntity<List<Map<String, Object>>> getViolations() {
        return ResponseEntity.ok(chargingWorkflowService.getViolationOverview());
    }

    @PostMapping("/admin/charging/users/{targetUserId}/restriction")
    public ResponseEntity<Map<String, Object>> updateCustomerRestriction(
            @PathVariable Integer targetUserId,
            @RequestParam(required = false) Integer adminId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveAdminId = resolveActorId(adminId, request);
        String action = payload != null && payload.get("action") != null ? payload.get("action").toString() : null;
        String reason = payload != null && payload.get("reason") != null ? payload.get("reason").toString() : null;
        return ResponseEntity.ok(chargingWorkflowService.updateCustomerRestriction(effectiveAdminId, targetUserId, action, reason));
    }

    @PostMapping("/admin/charging/registrations/{bookingId}/exception-refund")
    public ResponseEntity<Map<String, Object>> resolveExceptionRefund(
            @PathVariable Integer bookingId,
            @RequestParam(required = false) Integer adminId,
            @RequestBody Map<String, Object> payload,
            HttpServletRequest request) {
        Integer effectiveAdminId = resolveActorId(adminId, request);
        return ResponseEntity.ok(chargingWorkflowService.adminResolveExceptionRefund(effectiveAdminId, bookingId, payload));
    }

    @GetMapping("/admin/charging/audit-logs")
    public ResponseEntity<List<ChargingAuditLog>> getAuditLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) Integer entityId) {
        return ResponseEntity.ok(chargingWorkflowService.getAuditLogs(entityType, entityId));
    }

    // ==================== SECURITY & PARSING HELPERS ====================

    private Integer resolveCustomerUserId(Integer requestedUserId, HttpServletRequest request) {
        Integer authId = getAuthUserId(request);
        String role = getAuthRole(request);
        if (authId != null && "CUSTOMER".equalsIgnoreCase(role)) {
            if (requestedUserId != null && !requestedUserId.equals(authId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập dữ liệu của khách hàng khác");
            }
            return authId;
        }
        return requestedUserId != null ? requestedUserId : authId;
    }

    private Integer resolveActorId(Integer requestedId, HttpServletRequest request) {
        Integer authId = getAuthUserId(request);
        String role = getAuthRole(request);
        if (authId != null && "CUSTOMER".equalsIgnoreCase(role)) {
            if (requestedId != null && !requestedId.equals(authId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền thao tác thay cho tài khoản khác");
            }
            return authId;
        }
        return authId != null ? authId : requestedId;
    }

    private Integer getAuthUserId(HttpServletRequest request) {
        Object attr = request.getAttribute("authenticatedUserId");
        if (attr == null) return null;
        try {
            return Integer.parseInt(attr.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String getAuthRole(HttpServletRequest request) {
        Object attr = request.getAttribute("authenticatedUserRole");
        return attr != null ? attr.toString() : "";
    }

    private LocalDateTime parseDateTime(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        try {
            return LocalDateTime.parse(trimmed, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        } catch (Exception ignored) {
            return LocalDateTime.parse(trimmed);
        }
    }

    private Integer toIntObj(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        String s = o.toString().trim();
        return s.isEmpty() ? null : Integer.parseInt(s);
    }

    private BigDecimal toDecimal(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal bd) return bd;
        String s = o.toString().trim();
        return s.isEmpty() ? null : new BigDecimal(s);
    }
}
