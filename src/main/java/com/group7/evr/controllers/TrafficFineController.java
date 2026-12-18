package com.group7.evr.controllers;

import com.group7.evr.service.TrafficFineService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TrafficFineController {

    private final TrafficFineService trafficFineService;

    @GetMapping("/staff/traffic-fines")
    public ResponseEntity<List<Map<String, Object>>> getAllFines(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(trafficFineService.getAllFines(status));
    }

    @GetMapping("/staff/traffic-fines/lookup")
    public ResponseEntity<Map<String, Object>> lookupContract(
            @RequestParam String plateNumber,
            @RequestParam String violationTime) {
        String normalized = violationTime.trim();
        if (normalized.length() == 16) {
            normalized = normalized + ":00";
        }
        LocalDateTime vt = LocalDateTime.parse(normalized);
        return ResponseEntity.ok(trafficFineService.lookupContractByPlateAndTime(plateNumber, vt));
    }

    @PostMapping("/staff/traffic-fines")
    public ResponseEntity<Map<String, Object>> createFine(
            HttpServletRequest request,
            @RequestBody Map<String, Object> payload) {
        Integer staffId = resolveUserId(request, payload != null ? payload.get("staffId") : null);
        return ResponseEntity.ok(trafficFineService.createTrafficFine(staffId, payload));
    }

    @PutMapping("/staff/traffic-fines/{id}/status")
    public ResponseEntity<Map<String, Object>> updateFineStatus(
            @PathVariable Integer id,
            HttpServletRequest request,
            @RequestBody Map<String, Object> body) {
        Integer staffId = resolveUserId(request, body != null ? body.get("staffId") : null);
        String status = body != null && body.get("status") != null ? body.get("status").toString() : null;
        String paymentMethod = body != null && body.get("paymentMethod") != null ? body.get("paymentMethod").toString() : null;
        String notes = body != null && body.get("notes") != null ? body.get("notes").toString() : null;
        return ResponseEntity.ok(trafficFineService.updateFineStatus(id, staffId, status, paymentMethod, notes));
    }

    @GetMapping("/traffic-fines/my")
    public ResponseEntity<List<Map<String, Object>>> getMyFines(
            HttpServletRequest request,
            @RequestParam(required = false) Integer userId) {
        Integer customerId = resolveUserId(request, userId);
        return ResponseEntity.ok(trafficFineService.getCustomerFines(customerId));
    }

    @GetMapping("/traffic-fines/my/summary")
    public ResponseEntity<Map<String, Object>> getMySummary(
            HttpServletRequest request,
            @RequestParam(required = false) Integer userId) {
        Integer customerId = resolveUserId(request, userId);
        return ResponseEntity.ok(trafficFineService.getCustomerFineSummary(customerId));
    }

    @PutMapping("/traffic-fines/{id}/read")
    public ResponseEntity<Map<String, Object>> markAsRead(
            @PathVariable Integer id,
            HttpServletRequest request,
            @RequestParam(required = false) Integer userId) {
        Integer customerId = resolveUserId(request, userId);
        return ResponseEntity.ok(trafficFineService.markFineAsRead(id, customerId));
    }

    @PostMapping("/traffic-fines/{id}/pay")
    public ResponseEntity<Map<String, Object>> payFine(
            @PathVariable Integer id,
            HttpServletRequest request,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestParam(required = false) Integer userId) {
        Integer customerId = resolveUserId(request, userId);
        String paymentMethod = body != null && body.get("paymentMethod") != null ? body.get("paymentMethod").toString() : "VNPAY";
        return ResponseEntity.ok(trafficFineService.payFineByCustomer(id, customerId, paymentMethod));
    }

    private Integer resolveUserId(HttpServletRequest request, Object fallback) {
        Object attr = request.getAttribute("authenticatedUserId");
        if (attr != null) {
            if (attr instanceof Number n) return n.intValue();
            String s = attr.toString().trim();
            if (!s.isEmpty()) return Integer.parseInt(s);
        }
        if (fallback instanceof Number n) return n.intValue();
        if (fallback != null && !fallback.toString().isBlank()) {
            return Integer.parseInt(fallback.toString().trim());
        }
        throw new IllegalArgumentException("Không xác định được tài khoản người dùng.");
    }
}
