package com.group7.evr.service;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.User;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Service for Charging Station Bookings (Booking is dedicated to charging ports).
 */
public interface BookingService {
    Booking createChargingBooking(Integer userId, Integer stationId, Integer portId, Integer vehicleId,
                                  String vehiclePlate, LocalDateTime startTime, LocalDateTime endTime, String notes);
    Booking getBookingById(Integer bookingId);
    Map<String, Object> getBookingWithPayments(Integer bookingId);
    List<Booking> getUserBookings(Integer userId);
    Map<String, Object> getUserBookingsWithFilters(Integer userId, String status, String fromDate, String toDate, int page, int size);
    Booking cancelBooking(Integer bookingId, User actor);
    List<Booking> getStaffChargingQueue(Integer staffId, String status);
    Booking startChargingSession(Integer bookingId, Integer staffId, BigDecimal startBattery);
    Map<String, Object> completeChargingSession(Integer bookingId, Integer staffId, BigDecimal endBattery,
                                                BigDecimal energyConsumedKwh, String paymentMethod);
    Booking markNoShow(Integer bookingId, Integer staffId);
    Map<String, Object> getChargingRevenueReport(Integer stationId, LocalDateTime from, LocalDateTime to);
}
