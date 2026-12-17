package com.group7.evr.service.impl;

import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.BookingService;
import com.group7.evr.service.ChargingPortService;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Charging Station Booking Service.
 * Handles reserving ChargingPorts, preventing overlapping bookings with PESSIMISTIC_WRITE lock,
 * staff charging session check-in/checkout with hybrid pricing (slot + kWh + idle fee),
 * unified Payment creation (PaymentType.CHARGING_BOOKING), and charging revenue analytics.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BookingServiceImpl implements BookingService {

    private static final long MIN_DURATION_MINUTES = 30L;
    private static final long MAX_DURATION_MINUTES = 480L; // 8 hours
    private static final long IDLE_GRACE_MINUTES = 15L;
    private static final long CANCEL_DEADLINE_MINUTES = 30L;
    private static final DateTimeFormatter SLOT_FORMATTER = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
    private static final Set<BookingStatus> OVERLAP_STATUSES =
            Set.of(BookingStatus.PENDING, BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED,
                    BookingStatus.CHECKED_IN, BookingStatus.CHARGING, BookingStatus.IN_PROGRESS);

    private final BookingRepository bookingRepository;
    private final ChargingPortRepository chargingPortRepository;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final PaymentRepository paymentRepository;
    private final ChargingPortService chargingPortService;
    private final UserService userService;
    private final EmailService emailService;

    @Override
    @Transactional
    public Booking createChargingBooking(Integer userId, Integer stationId, Integer portId, Integer vehicleId,
                                         String vehiclePlate, LocalDateTime startTime, LocalDateTime endTime, String notes) {
        if (startTime == null || endTime == null) {
            throw new IllegalArgumentException("Thời gian bắt đầu và kết thúc sạc không được để trống");
        }
        if (!startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("Thời gian bắt đầu phải trước thời gian kết thúc");
        }
        if (startTime.isBefore(LocalDateTime.now().minusMinutes(5))) {
            throw new IllegalArgumentException("Thời gian bắt đầu không được nằm trong quá khứ");
        }
        long durationMinutes = Duration.between(startTime, endTime).toMinutes();
        if (durationMinutes < MIN_DURATION_MINUTES || durationMinutes > MAX_DURATION_MINUTES) {
            throw new IllegalArgumentException("Thời lượng đặt trụ sạc phải từ 30 phút đến 8 giờ");
        }
        if (portId == null) {
            throw new IllegalArgumentException("Vui lòng chọn trụ sạc");
        }

        User user = userService.getUserById(userId);
        // Acquire pessimistic write lock on ChargingPort to prevent concurrent double booking
        ChargingPort port = chargingPortRepository.findByIdForUpdate(portId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc #" + portId));

        Station station = port.getStation();
        if (station == null) {
            throw new IllegalStateException("Trụ sạc chưa thuộc trạm nào");
        }
        if (stationId != null && !station.getStationId().equals(stationId)) {
            throw new IllegalArgumentException("Trụ sạc không thuộc trạm đã chọn");
        }
        if (port.getStatus() == ChargingPortStatus.MAINTENANCE || port.getStatus() == ChargingPortStatus.OFFLINE) {
            throw new IllegalStateException("Trụ sạc " + port.getPortCode() + " hiện đang bảo trì hoặc ngoại tuyến");
        }

        validateOperatingHours(station, startTime, endTime);

        List<Booking> overlaps = bookingRepository.findOverlappingPortBookings(portId, startTime, endTime, OVERLAP_STATUSES);
        if (!overlaps.isEmpty()) {
            Booking first = overlaps.get(0);
            throw new IllegalStateException(String.format(
                    "Trụ sạc %s đã có lịch đặt trong khung giờ %s - %s. Vui lòng chọn khung giờ khác.",
                    port.getPortCode(),
                    first.getStartTime().format(SLOT_FORMATTER),
                    first.getEndTime().format(SLOT_FORMATTER)
            ));
        }

        Vehicle linkedVehicle = null;
        String resolvedPlate = vehiclePlate != null ? vehiclePlate.trim() : "";
        if (vehicleId != null) {
            linkedVehicle = vehicleRepository.findById(vehicleId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe #" + vehicleId));
            if (resolvedPlate.isEmpty() && linkedVehicle.getPlateNumber() != null) {
                resolvedPlate = linkedVehicle.getPlateNumber();
            }
        }
        if (resolvedPlate.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng nhập biển số xe hoặc chọn xe đang thuê");
        }

        BigDecimal estimatedHours = BigDecimal.valueOf(durationMinutes)
                .divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
        BigDecimal estimatedPrice = port.getHourlyRate()
                .multiply(estimatedHours)
                .setScale(0, RoundingMode.HALF_UP);

        Booking booking = new Booking();
        booking.setUser(user);
        booking.setStation(station);
        booking.setPort(port);
        booking.setVehicle(linkedVehicle);
        booking.setVehiclePlate(resolvedPlate.toUpperCase());
        booking.setStartTime(startTime);
        booking.setEndTime(endTime);
        booking.setEstimatedPrice(estimatedPrice);
        booking.setIdleFee(BigDecimal.ZERO);
        booking.setBookingStatus(BookingStatus.CONFIRMED);
        booking.setNotes(notes);
        booking.setCreatedAt(LocalDateTime.now());

        Booking saved = bookingRepository.save(booking);
        userService.logAudit(user, "Created charging booking #" + saved.getBookingId() + " on port " + port.getPortCode());
        try {
            emailService.sendBookingConfirmation(saved);
        } catch (Exception ex) {
            log.warn("Failed to send charging booking confirmation email: {}", ex.getMessage());
        }
        return saved;
    }

    private void validateOperatingHours(Station station, LocalDateTime startTime, LocalDateTime endTime) {
        String hours = station.getOperatingHours();
        if (hours == null || hours.isBlank() || hours.contains("24/7")) {
            return;
        }
        String[] parts = hours.split("-");
        if (parts.length != 2) return;
        try {
            LocalTime open = LocalTime.parse(parts[0].trim());
            LocalTime close = LocalTime.parse(parts[1].trim());
            if (startTime.toLocalTime().isBefore(open) || endTime.toLocalTime().isAfter(close)) {
                throw new IllegalArgumentException("Khung giờ đặt sạc phải nằm trong giờ hoạt động của trạm (" + hours + ")");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ignored) {
            // Non-standard operatingHours text — skip strict check
        }
    }

    @Override
    public Booking getBookingById(Integer bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lịch đặt sạc #" + bookingId));
    }

    @Override
    public Map<String, Object> getBookingWithPayments(Integer bookingId) {
        Booking booking = getBookingById(bookingId);
        Map<String, Object> res = new HashMap<>();
        res.put("booking", booking);
        res.put("payments", paymentRepository.findByBookingBookingId(bookingId));
        return res;
    }

    @Override
    public List<Booking> getUserBookings(Integer userId) {
        return bookingRepository.findByUserUserId(userId);
    }

    @Override
    public Map<String, Object> getUserBookingsWithFilters(Integer userId, String status, String fromDate, String toDate, int page, int size) {
        List<Booking> all = bookingRepository.findByUserUserId(userId);
        BookingStatus statusEnum = (status != null && !status.isBlank()) ? BookingStatus.fromString(status) : null;

        List<Booking> filtered = all.stream()
                .filter(b -> statusEnum == null || b.getBookingStatus() == statusEnum)
                .filter(b -> fromDate == null || fromDate.isBlank()
                        || (b.getStartTime() != null && b.getStartTime().toLocalDate().toString().compareTo(fromDate) >= 0))
                .filter(b -> toDate == null || toDate.isBlank()
                        || (b.getStartTime() != null && b.getStartTime().toLocalDate().toString().compareTo(toDate) <= 0))
                .sorted(Comparator.comparing(Booking::getBookingId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        int safeSize = Math.max(1, size);
        int start = Math.max(0, page) * safeSize;
        int end = Math.min(start + safeSize, filtered.size());
        List<Booking> paged = start >= filtered.size() ? Collections.emptyList() : filtered.subList(start, end);

        Map<String, Object> response = new HashMap<>();
        response.put("bookings", paged);
        response.put("totalCount", filtered.size());
        response.put("page", page);
        response.put("size", safeSize);
        response.put("totalPages", (int) Math.ceil((double) filtered.size() / safeSize));
        return response;
    }

    @Override
    @Transactional
    public Booking cancelBooking(Integer bookingId, User actor) {
        Booking booking = getBookingById(bookingId);
        if (booking.getBookingStatus() == BookingStatus.CANCELLED || booking.getBookingStatus() == BookingStatus.COMPLETED) {
            return booking;
        }
        if (booking.getBookingStatus() == BookingStatus.CHARGING) {
            throw new IllegalStateException("Không thể hủy phiên sạc đang diễn ra");
        }
        boolean isStaffOrAdmin = actor != null && (actor.getRole() == UserRole.STAFF || actor.getRole() == UserRole.ADMIN);
        if (!isStaffOrAdmin && booking.getStartTime() != null
                && LocalDateTime.now().isAfter(booking.getStartTime().minusMinutes(CANCEL_DEADLINE_MINUTES))) {
            throw new IllegalStateException("Chỉ có thể hủy lịch sạc trước giờ bắt đầu tối thiểu 30 phút");
        }

        booking.setBookingStatus(BookingStatus.CANCELLED);
        Booking saved = bookingRepository.save(booking);
        userService.logAudit(actor, "Cancelled charging booking #" + bookingId);
        return saved;
    }

    @Override
    public List<Booking> getStaffChargingQueue(Integer staffId, String status) {
        User staff = userService.getUserById(staffId);
        if (staff.getRole() != UserRole.STAFF && staff.getRole() != UserRole.ADMIN) {
            throw new IllegalStateException("Chỉ nhân viên trạm mới có quyền truy cập hàng đợi sạc");
        }
        if (staff.getStation() == null || staff.getStation().getStationId() == null) {
            throw new IllegalStateException("Nhân viên chưa được phân công trạm");
        }
        Integer stationId = staff.getStation().getStationId();
        if (status != null && !status.isBlank()) {
            return bookingRepository.findByStationStationIdAndBookingStatusIn(stationId, List.of(BookingStatus.fromString(status)));
        }
        return bookingRepository.findByStationStationId(stationId).stream()
                .sorted(Comparator.comparing(Booking::getStartTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    @Transactional
    public Booking startChargingSession(Integer bookingId, Integer staffId, BigDecimal startBattery) {
        Booking booking = getBookingById(bookingId);
        User staff = userService.getUserById(staffId);

        if (booking.getBookingStatus() == BookingStatus.CHARGING) {
            return booking;
        }
        if (booking.getBookingStatus() != BookingStatus.CONFIRMED && booking.getBookingStatus() != BookingStatus.PENDING) {
            throw new IllegalStateException("Không thể bắt đầu phiên sạc ở trạng thái " + booking.getBookingStatus());
        }
        if (startBattery != null && (startBattery.compareTo(BigDecimal.ZERO) < 0 || startBattery.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalArgumentException("Phần trăm pin ban đầu phải nằm trong khoảng 0 - 100%");
        }

        booking.setBookingStatus(BookingStatus.CHARGING);
        booking.setStaff(staff);
        booking.setActualStartTime(LocalDateTime.now());
        if (startBattery != null) {
            booking.setStartBattery(startBattery);
        }

        ChargingPort port = booking.getPort();
        if (port != null) {
            port.setStatus(ChargingPortStatus.OCCUPIED);
            chargingPortRepository.save(port);
            chargingPortService.syncStationSlotCounts(port.getStation().getStationId());
        }

        Booking saved = bookingRepository.save(booking);
        userService.logAudit(staff, "Started charging session for booking #" + bookingId);
        return saved;
    }

    @Override
    @Transactional
    public Map<String, Object> completeChargingSession(Integer bookingId, Integer staffId, BigDecimal endBattery,
                                                       BigDecimal energyConsumedKwh, String paymentMethod) {
        Booking booking = getBookingById(bookingId);
        User staff = userService.getUserById(staffId);

        if (booking.getBookingStatus() != BookingStatus.CHARGING) {
            throw new IllegalStateException("Chỉ có thể kết thúc phiên sạc đang ở trạng thái CHARGING");
        }
        if (energyConsumedKwh == null || energyConsumedKwh.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Sản lượng điện tiêu thụ (kWh) phải >= 0");
        }
        if (endBattery != null) {
            if (endBattery.compareTo(BigDecimal.ZERO) < 0 || endBattery.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Phần trăm pin cuối phải từ 0 - 100%");
            }
            if (booking.getStartBattery() != null && endBattery.compareTo(booking.getStartBattery()) < 0) {
                throw new IllegalArgumentException("Phần trăm pin cuối không thể nhỏ hơn pin ban đầu");
            }
        }

        LocalDateTime actualStart = booking.getActualStartTime() != null ? booking.getActualStartTime() : booking.getStartTime();
        LocalDateTime actualEnd = LocalDateTime.now();

        ChargingPort port = booking.getPort();
        long billedMinutes = Math.max(MIN_DURATION_MINUTES, Math.max(1L, Duration.between(actualStart, actualEnd).toMinutes()));
        BigDecimal slotFee = BigDecimal.valueOf(billedMinutes)
                .divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP)
                .multiply(port.getHourlyRate())
                .setScale(0, RoundingMode.HALF_UP);

        BigDecimal energyFee = energyConsumedKwh
                .multiply(port.getPricePerKwh())
                .setScale(0, RoundingMode.HALF_UP);

        long overstayMinutes = 0L;
        if (booking.getEndTime() != null && actualEnd.isAfter(booking.getEndTime().plusMinutes(IDLE_GRACE_MINUTES))) {
            overstayMinutes = Duration.between(booking.getEndTime().plusMinutes(IDLE_GRACE_MINUTES), actualEnd).toMinutes();
        }
        BigDecimal idleFee = BigDecimal.valueOf(overstayMinutes)
                .multiply(port.getIdleFeePerMinute())
                .setScale(0, RoundingMode.HALF_UP);

        BigDecimal totalPrice = slotFee.add(energyFee).add(idleFee);

        booking.setActualEndTime(actualEnd);
        booking.setEndBattery(endBattery);
        booking.setEnergyConsumedKwh(energyConsumedKwh);
        booking.setIdleFee(idleFee);
        booking.setTotalPrice(totalPrice);
        booking.setBookingStatus(BookingStatus.COMPLETED);
        booking.setStaff(staff);
        Booking savedBooking = bookingRepository.save(booking);

        // Release port & resync station available slots
        port.setStatus(ChargingPortStatus.AVAILABLE);
        chargingPortRepository.save(port);
        chargingPortService.syncStationSlotCounts(port.getStation().getStationId());

        // Sync EVR vehicle battery if this session charged a fleet vehicle
        if (booking.getVehicle() != null && endBattery != null) {
            Vehicle vehicle = booking.getVehicle();
            vehicle.setBatteryLevel(endBattery);
            vehicleRepository.save(vehicle);
        }

        PaymentMethod method = PaymentMethod.E_WALLET;
        if (paymentMethod != null && !paymentMethod.isBlank()) {
            try {
                method = PaymentMethod.valueOf(paymentMethod.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                method = PaymentMethod.E_WALLET;
            }
        }

        // Create unified Payment entry (PaymentType = CHARGING_BOOKING)
        Payment payment = new Payment();
        payment.setBooking(savedBooking);
        payment.setPaymentType(PaymentType.CHARGING_BOOKING);
        payment.setMethod(method);
        payment.setAmount(totalPrice);
        payment.setPaymentDate(LocalDateTime.now());
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setTransactionRef("TXN-CH-" + savedBooking.getBookingId() + "-" + System.currentTimeMillis() % 10000);
        Payment savedPayment = paymentRepository.save(payment);

        userService.logAudit(staff, "Completed charging booking #" + bookingId + " (" + energyConsumedKwh + " kWh, total " + totalPrice + ")");

        Map<String, Object> result = new HashMap<>();
        result.put("booking", savedBooking);
        result.put("payment", savedPayment);
        result.put("breakdown", Map.of(
                "billedMinutes", billedMinutes,
                "slotFee", slotFee,
                "energyFee", energyFee,
                "overstayMinutes", overstayMinutes,
                "idleFee", idleFee,
                "totalPrice", totalPrice
        ));
        return result;
    }

    @Override
    @Transactional
    public Booking markNoShow(Integer bookingId, Integer staffId) {
        Booking booking = getBookingById(bookingId);
        User staff = userService.getUserById(staffId);
        if (booking.getBookingStatus() != BookingStatus.CONFIRMED && booking.getBookingStatus() != BookingStatus.PENDING) {
            throw new IllegalStateException("Chỉ có thể đánh dấu NO_SHOW khi lịch sạc đang CONFIRMED/PENDING");
        }
        booking.setBookingStatus(BookingStatus.NO_SHOW);
        booking.setStaff(staff);
        Booking saved = bookingRepository.save(booking);
        userService.logAudit(staff, "Marked charging booking #" + bookingId + " as NO_SHOW");
        return saved;
    }

    @Override
    public Map<String, Object> getChargingRevenueReport(Integer stationId, LocalDateTime from, LocalDateTime to) {
        List<Booking> allCompleted = stationId != null
                ? bookingRepository.findByStationStationIdAndBookingStatusIn(stationId, List.of(BookingStatus.COMPLETED))
                : bookingRepository.findByBookingStatus(BookingStatus.COMPLETED);

        List<Booking> filtered = allCompleted.stream()
                .filter(b -> b.getStartTime() != null)
                .filter(b -> from == null || !b.getStartTime().isBefore(from))
                .filter(b -> to == null || !b.getStartTime().isAfter(to))
                .toList();

        BigDecimal totalRevenue = filtered.stream()
                .map(Booking::getTotalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalKwh = filtered.stream()
                .map(Booking::getEnergyConsumedKwh)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal avgRevenue = filtered.isEmpty()
                ? BigDecimal.ZERO
                : totalRevenue.divide(BigDecimal.valueOf(filtered.size()), 2, RoundingMode.HALF_UP);

        Map<String, Object> report = new HashMap<>();
        report.put("totalRevenue", totalRevenue);
        report.put("totalEnergyKwh", totalKwh);
        report.put("completedSessions", filtered.size());
        report.put("averageRevenuePerSession", avgRevenue);

        List<Station> stations = stationId != null
                ? stationRepository.findById(stationId).map(List::of).orElse(List.of())
                : stationRepository.findAll();

        List<Map<String, Object>> byStation = stations.stream().map(st -> {
            List<Booking> stBookings = filtered.stream()
                    .filter(b -> b.getStation() != null && st.getStationId().equals(b.getStation().getStationId()))
                    .toList();
            BigDecimal stRev = stBookings.stream().map(Booking::getTotalPrice).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal stKwh = stBookings.stream().map(Booking::getEnergyConsumedKwh).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            Map<String, Object> row = new HashMap<>();
            row.put("stationId", st.getStationId());
            row.put("name", st.getName());
            row.put("sessions", stBookings.size());
            row.put("energyKwh", stKwh);
            row.put("revenue", stRev);
            return row;
        }).toList();

        report.put("stations", byStation);
        return report;
    }
}
