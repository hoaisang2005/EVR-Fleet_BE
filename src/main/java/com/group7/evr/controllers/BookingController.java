package com.group7.evr.controllers;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.User;
import com.group7.evr.service.BookingService;
import com.group7.evr.service.UserService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * REST Controller for Charging Station Bookings.
 * Vehicle rentals use ContractController (/api/contracts); Booking is exclusively for charging stations/ports.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BookingController {
    private final BookingService bookingService;
    private final UserService userService;

    @PostMapping("/bookings")
    public ResponseEntity<Booking> createChargingBooking(
            @RequestParam Integer userId,
            @RequestBody CreateChargingBookingRequest request) {
        LocalDateTime start = parseFlexibleDateTime(request.getStartTime());
        LocalDateTime end = parseFlexibleDateTime(request.getEndTime());
        Booking created = bookingService.createChargingBooking(
                userId,
                request.getStationId(),
                request.getPortId(),
                request.getVehicleId(),
                request.getVehiclePlate(),
                start,
                end,
                request.getNotes()
        );
        return ResponseEntity.ok(created);
    }

    @GetMapping("/bookings/{id}")
    public ResponseEntity<Map<String, Object>> getBookingById(@PathVariable Integer id) {
        return ResponseEntity.ok(bookingService.getBookingWithPayments(id));
    }

    @GetMapping("/bookings/user")
    public ResponseEntity<List<Booking>> getUserBookings(@RequestParam Integer userId) {
        return ResponseEntity.ok(bookingService.getUserBookings(userId));
    }

    @GetMapping("/bookings/user/{userId}")
    public ResponseEntity<Map<String, Object>> getUserBookingsAdvanced(
            @PathVariable Integer userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(bookingService.getUserBookingsWithFilters(userId, status, fromDate, toDate, page, size));
    }

    @DeleteMapping("/bookings/{id}")
    public ResponseEntity<Booking> cancelBooking(
            @PathVariable Integer id,
            @RequestParam Integer userId) {
        User actor = userService.getUserById(userId);
        return ResponseEntity.ok(bookingService.cancelBooking(id, actor));
    }

    // Staff charging operations
    @GetMapping("/staff/bookings/queue")
    public ResponseEntity<List<Booking>> getStaffChargingQueue(
            @RequestParam Integer staffId,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(bookingService.getStaffChargingQueue(staffId, status));
    }

    @PutMapping("/bookings/{id}/start")
    public ResponseEntity<Booking> startCharging(
            @PathVariable Integer id,
            @RequestParam Integer staffId,
            @RequestBody(required = false) Map<String, Object> body) {
        BigDecimal startBattery = body != null && body.get("startBattery") != null
                ? new BigDecimal(body.get("startBattery").toString())
                : null;
        return ResponseEntity.ok(bookingService.startChargingSession(id, staffId, startBattery));
    }

    @PutMapping("/bookings/{id}/complete")
    public ResponseEntity<Map<String, Object>> completeCharging(
            @PathVariable Integer id,
            @RequestParam Integer staffId,
            @RequestBody CompleteChargingRequest request) {
        return ResponseEntity.ok(bookingService.completeChargingSession(
                id,
                staffId,
                request.getEndBattery(),
                request.getEnergyConsumedKwh(),
                request.getPaymentMethod()
        ));
    }

    @PutMapping("/bookings/{id}/no-show")
    public ResponseEntity<Booking> markNoShow(
            @PathVariable Integer id,
            @RequestParam Integer staffId) {
        return ResponseEntity.ok(bookingService.markNoShow(id, staffId));
    }

    // Admin charging revenue report
    @GetMapping("/admin/reports/charging")
    public ResponseEntity<Map<String, Object>> getChargingReport(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        LocalDateTime fromDate = (from != null && !from.isBlank()) ? parseFlexibleDateTime(from) : null;
        LocalDateTime toDate = (to != null && !to.isBlank()) ? parseFlexibleDateTime(to) : null;
        return ResponseEntity.ok(bookingService.getChargingRevenueReport(stationId, fromDate, toDate));
    }

    private LocalDateTime parseFlexibleDateTime(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        try {
            return LocalDateTime.parse(trimmed, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        } catch (Exception ignored) {
            return LocalDateTime.parse(trimmed);
        }
    }

    @Data
    public static class CreateChargingBookingRequest {
        private Integer stationId;
        private Integer portId;
        private Integer vehicleId;
        private String vehiclePlate;
        private String startTime;
        private String endTime;
        private String notes;
    }

    @Data
    public static class CompleteChargingRequest {
        private BigDecimal endBattery;
        private BigDecimal energyConsumedKwh;
        private String paymentMethod;
    }
}
