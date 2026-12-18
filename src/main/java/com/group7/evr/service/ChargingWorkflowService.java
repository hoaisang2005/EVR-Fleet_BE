package com.group7.evr.service;

import com.group7.evr.entity.*;
import com.group7.evr.enums.ChargingPortStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface ChargingWorkflowService {

    // Policy
    ChargingPolicyConfig getActivePolicy();
    ChargingPolicyConfig updatePolicy(Integer adminId, Map<String, Object> updates);

    // Customer discovery & estimation
    Map<String, Object> getEligibleVehiclesForCustomer(Integer userId);
    Map<String, Object> estimateCharging(Integer userId, Integer contractId, Integer portId,
                                         BigDecimal currentBattery, BigDecimal targetBattery,
                                         Integer requestedDurationMinutes);
    default Map<String, Object> estimateCharging(Integer userId, Integer contractId, Integer portId,
                                                 BigDecimal currentBattery, BigDecimal targetBattery,
                                                 Integer requestedDurationMinutes, Boolean externalVehicle,
                                                 BigDecimal externalBatteryCapacityKwh) {
        return estimateCharging(userId, contractId, portId, currentBattery, targetBattery, requestedDurationMinutes);
    }
    List<Map<String, Object>> getStationPortsWithAvailability(Integer stationId, LocalDateTime startTime, LocalDateTime endTime);

    // Registration, 5-min hold, demo payment
    Map<String, Object> createRegistration(Integer userId, Map<String, Object> payload);
    Map<String, Object> processDemoPayment(Integer bookingId, Integer userId, Map<String, Object> payload);
    int expireStaleHolds();
    int expireStaleHoldsAt(LocalDateTime referenceNow);

    // Check-in, Start, Extend, End
    Map<String, Object> checkIn(Integer userId, Map<String, Object> payload);
    Map<String, Object> startSession(Integer bookingId, Integer userId, Map<String, Object> payload);
    Map<String, Object> extendSession(Integer bookingId, Integer userId, Integer additionalMinutes);
    Map<String, Object> endSession(Integer bookingId, Integer userId, Map<String, Object> payload);

    // Cancellation & No-show & Unclosed session
    Map<String, Object> cancelRegistration(Integer bookingId, Integer actorUserId, String reason);
    Map<String, Object> processNoShow(Integer bookingId, Integer actorUserId, String reason, LocalDateTime referenceNow);
    Map<String, Object> handleUnclosedSession(Integer bookingId, Integer actorUserId, Map<String, Object> payload);

    // Hooks from Vehicle Return & Port Status Change
    List<Booking> cancelUnusedRegistrationsForVehicleReturn(Contract contract, User actor);
    List<Booking> handlePortUnavailable(ChargingPort port, ChargingPortStatus oldStatus, ChargingPortStatus newStatus, User actor, String reason);

    // History & Monitoring
    Map<String, Object> getRegistrationDetail(Integer bookingId, Integer requesterId, String requesterRole);
    Map<String, Object> getCustomerChargingHistory(Integer userId);
    Map<String, Object> getVehicleChargingHistory(Integer vehicleId);
    Map<String, Object> getStationChargingHistory(Integer stationId);
    Map<String, Object> getStaffMonitoringOverview(Integer staffId, Integer stationIdFilter, String statusFilter);

    // Admin Violation & Refund Exception Management
    List<Map<String, Object>> getViolationOverview();
    Map<String, Object> updateCustomerRestriction(Integer adminId, Integer targetUserId, String action, String reason);
    Map<String, Object> adminResolveExceptionRefund(Integer adminId, Integer bookingId, Map<String, Object> payload);
    List<ChargingAuditLog> getAuditLogs(String entityType, Integer entityId);
}
