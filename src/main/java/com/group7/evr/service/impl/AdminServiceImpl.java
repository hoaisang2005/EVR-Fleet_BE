package com.group7.evr.service.impl;

import com.group7.evr.entity.*;
import com.group7.evr.enums.BookingStatus;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.ContractStatus;
import com.group7.evr.enums.FeedbackType;
import com.group7.evr.enums.PaymentStatus;
import com.group7.evr.enums.PaymentType;
import com.group7.evr.enums.ReportType;
import com.group7.evr.enums.UserRole;
import com.group7.evr.enums.VehicleStatus;
import com.group7.evr.repository.*;
import com.group7.evr.service.AdminService;
import com.group7.evr.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class AdminServiceImpl implements AdminService {
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private StationRepository stationRepository;
    @Autowired
    private ContractRepository contractRepository;
    @Autowired
    private BookingRepository bookingRepository;
    @Autowired
    private ChargingPortRepository chargingPortRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CustomerRiskFlagRepository customerRiskFlagRepository;
    @Autowired
    private StaffScheduleRepository staffScheduleRepository;
    @Autowired
    private VehicleConditionReportRepository reportRepository;
    @Autowired
    private MaintenanceRepository maintenanceRepository;
    @Autowired
    private FeedbackRepository feedbackRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private UserService userService;

    @Override
    public Map<String, Object> getFleetSummary(Integer stationId) {
        List<Vehicle> vehicles = stationId != null
                ? vehicleRepository.findByStationStationId(stationId)
                : vehicleRepository.findAll();
        long available = vehicles.stream().filter(v -> v.getStatus() == VehicleStatus.AVAILABLE).count();
        long inUse = vehicles.stream().filter(v -> v.getStatus() == VehicleStatus.RENTED).count();
        long maintenance = vehicles.stream().filter(v -> v.getStatus() == VehicleStatus.MAINTENANCE).count();

        List<Contract> completedContracts = stationId != null
                ? contractRepository.findByStationStationIdAndStatusIn(stationId, List.of(ContractStatus.COMPLETED))
                : contractRepository.findByStatus(ContractStatus.COMPLETED);
        List<Booking> completedBookings = stationId != null
                ? bookingRepository.findByStationStationIdAndBookingStatusIn(stationId, List.of(BookingStatus.COMPLETED))
                : bookingRepository.findByBookingStatus(BookingStatus.COMPLETED);

        BigDecimal contractRevenue = completedContracts.stream()
                .map(Contract::getTotalPrice).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal chargingRevenue = completedBookings.stream()
                .map(Booking::getTotalPrice).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);

        long totalPorts = stationId != null
                ? chargingPortRepository.countByStationStationId(stationId)
                : chargingPortRepository.count();
        long totalContracts = stationId != null
                ? contractRepository.findByStationStationId(stationId).size()
                : contractRepository.count();
        long totalBookings = stationId != null
                ? bookingRepository.findByStationStationId(stationId).size()
                : bookingRepository.count();

        Map<String, Object> summary = new HashMap<>();
        summary.put("stationId", stationId);
        summary.put("totalVehicles", vehicles.size());
        summary.put("availableVehicles", available);
        summary.put("vehiclesInUse", inUse);
        summary.put("maintenanceVehicles", maintenance);
        summary.put("totalStations", stationId != null ? 1L : stationRepository.count());
        summary.put("totalChargingPorts", totalPorts);
        summary.put("totalUsers", userRepository.count());
        summary.put("totalContracts", totalContracts);
        summary.put("totalBookings", totalBookings);
        summary.put("rentalRevenue", contractRevenue);
        summary.put("chargingRevenue", chargingRevenue);
        summary.put("totalRevenue", contractRevenue.add(chargingRevenue));

        List<Payment> payments = paymentRepository.findAll().stream()
                .filter(p -> {
                    if (stationId == null) return true;
                    if (p.getContract() != null && p.getContract().getStation() != null) {
                        return stationId.equals(p.getContract().getStation().getStationId());
                    }
                    if (p.getBooking() != null && p.getBooking().getStation() != null) {
                        return stationId.equals(p.getBooking().getStation().getStationId());
                    }
                    return false;
                })
                .toList();

        BigDecimal heldDeposits = payments.stream()
                .filter(p -> PaymentStatus.HELD.equals(p.getStatus())
                        && (PaymentType.DEPOSIT.equals(p.getPaymentType())
                        || PaymentType.CHARGING_DEPOSIT.equals(p.getPaymentType())))
                .map(Payment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalRefunded = payments.stream()
                .filter(p -> (PaymentStatus.REFUNDED.equals(p.getStatus())
                        || PaymentStatus.PARTIALLY_REFUNDED.equals(p.getStatus()))
                        && (PaymentType.CHARGING_REFUND.equals(p.getPaymentType())
                        || PaymentType.DEPOSIT.equals(p.getPaymentType())
                        || (PaymentType.CHARGING_BOOKING.equals(p.getPaymentType()) && p.getRefundDate() != null)))
                .map(Payment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long pendingRefundRequests = feedbackRepository.findByTypeAndStatus(FeedbackType.COMPLAINT, ComplaintStatus.PENDING).stream()
                .filter(f -> f.getComment() != null && f.getComment().startsWith(RefundRequestServiceImpl.TAG_PREFIX))
                .count();

        summary.put("heldDeposits", heldDeposits);
        summary.put("totalRefunded", totalRefunded);
        summary.put("pendingRefundRequests", pendingRefundRequests);
        return summary;
    }

    @Override
    public Vehicle dispatchVehicle(Integer fromStationId, Integer toStationId, Integer vehicleId) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId).orElseThrow();
        Station targetStation = stationRepository.findById(toStationId).orElseThrow();
        if (vehicle.getStation() == null || !vehicle.getStation().getStationId().equals(fromStationId)) {
            throw new RuntimeException("Vehicle not at source station");
        }

        vehicle.setStation(targetStation);
        Vehicle updatedVehicle = vehicleRepository.save(vehicle);
        userService.logAudit(null, "Dispatched vehicle " + vehicleId + " from station " + fromStationId + " to " + toStationId);
        return updatedVehicle;
    }

    @Override
    public List<Map<String, Object>> getCustomers() {
        List<User> customers = userRepository.findAll().stream()
                .filter(u -> UserRole.CUSTOMER.equals(u.getRole()))
                .toList();

        return customers.stream().map(customer -> {
            List<CustomerRiskFlag> flags = customerRiskFlagRepository
                    .findByCustomerUserIdOrderByCreatedAtAsc(customer.getUserId());
            List<Map<String, Object>> flagList = flags.stream().map(f -> {
                Map<String, Object> fm = new HashMap<>();
                fm.put("flagId", f.getFlagId());
                fm.put("riskScore", f.getRiskScore());
                fm.put("reason", f.getReason());
                fm.put("createdAt", f.getCreatedAt());
                return fm;
            }).toList();

            Map<String, Object> row = new HashMap<>();
            row.put("userId", customer.getUserId());
            row.put("name", customer.getName());
            row.put("email", customer.getEmail());
            row.put("phone", customer.getPhone());
            row.put("status", customer.getStatus() != null ? customer.getStatus().name() : null);
            row.put("emailVerified", customer.getEmailVerified());
            row.put("station", customer.getStation());
            row.put("riskFlags", flagList);
            row.put("riskFlag", flagList.isEmpty() ? null : flagList.get(flagList.size() - 1));
            return row;
        }).toList();
    }

    @Override
    public CustomerRiskFlag flagCustomer(Integer customerId, Integer adminId, String reason, Integer riskScore) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new IllegalArgumentException("Lý do gắn cờ rủi ro không được để trống");
        }
        if (riskScore == null || riskScore < 1 || riskScore > 10) {
            throw new IllegalArgumentException("Điểm rủi ro phải nằm trong khoảng 1 đến 10");
        }

        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khách hàng #" + customerId));
        User admin = adminId != null ? userRepository.findById(adminId).orElse(null) : null;

        CustomerRiskFlag flag = new CustomerRiskFlag();
        flag.setCustomer(customer);
        flag.setFlaggedByAdmin(admin);
        flag.setReason(reason.trim());
        flag.setRiskScore(riskScore);
        flag.setCreatedAt(LocalDateTime.now());

        CustomerRiskFlag saved = customerRiskFlagRepository.save(flag);
        userService.logAudit(admin, "Flagged customer #" + customerId + " (riskScore=" + riskScore + "): " + reason.trim());
        return saved;
    }

    @Override
    public List<Feedback> getComplaintsByStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return feedbackRepository.findByType(FeedbackType.COMPLAINT);
        }
        ComplaintStatus complaintStatus = ComplaintStatus.fromString(status);
        return feedbackRepository.findByTypeAndStatus(FeedbackType.COMPLAINT, complaintStatus);
    }

    @Override
    public List<User> getStaffByStation(Integer stationId) {
        return userRepository.findAll().stream()
                .filter(user -> user.getRole() != null && "STAFF".equalsIgnoreCase(user.getRole().name()))
                .filter(user -> stationId == null || (user.getStation() != null && user.getStation().getStationId().equals(stationId)))
                .toList();
    }

    @Override
    public Map<String, Object> getStaffPerformance(Integer staffId) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên #" + staffId));
        if (!UserRole.STAFF.equals(staff.getRole())) {
            throw new IllegalArgumentException("Người dùng #" + staffId + " không phải nhân viên trạm");
        }

        List<VehicleConditionReport> staffReports = reportRepository.findAll().stream()
                .filter(r -> r.getStaff() != null && staffId.equals(r.getStaff().getUserId()))
                .toList();
        long preReports = staffReports.stream().filter(r -> ReportType.PRE_RENTAL.equals(r.getReportType())).count();
        long postReports = staffReports.stream().filter(r -> ReportType.POST_RENTAL.equals(r.getReportType())).count();

        List<Contract> staffContracts = contractRepository.findAll().stream()
                .filter(c -> c.getStaff() != null && staffId.equals(c.getStaff().getUserId()))
                .toList();
        long signedContracts = staffContracts.stream().filter(c -> c.getSignedAt() != null).count();
        long completedContracts = staffContracts.stream().filter(c -> ContractStatus.COMPLETED.equals(c.getStatus())).count();

        long totalHandovers = Math.max(preReports, signedContracts);
        long totalReturns = Math.max(postReports, completedContracts);

        long totalMaintenance = maintenanceRepository.findAll().stream()
                .filter(m -> m.getStaff() != null && staffId.equals(m.getStaff().getUserId()))
                .count();

        List<Integer> contractIds = staffContracts.stream()
                .map(Contract::getContractId)
                .filter(Objects::nonNull)
                .toList();
        List<Feedback> relatedFeedbacks = feedbackRepository.findAll().stream()
                .filter(f -> FeedbackType.REVIEW.equals(f.getType()))
                .filter(f -> f.getContract() != null && contractIds.contains(f.getContract().getContractId()))
                .filter(f -> f.getStars() != null)
                .toList();

        Double averageRating = relatedFeedbacks.isEmpty()
                ? null
                : BigDecimal.valueOf(relatedFeedbacks.stream().mapToInt(Feedback::getStars).average().orElse(0.0))
                        .setScale(2, RoundingMode.HALF_UP)
                        .doubleValue();

        List<String> activitySummary = auditLogRepository.findAll().stream()
                .filter(log -> log.getUser() != null && staffId.equals(log.getUser().getUserId()))
                .sorted(Comparator.comparing(AuditLog::getTimestamp, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(10)
                .map(log -> (log.getTimestamp() != null ? log.getTimestamp().toString() + " — " : "") + log.getAction())
                .toList();

        Map<String, Object> performance = new HashMap<>();
        performance.put("staffId", staffId);
        performance.put("staffName", staff.getName());
        performance.put("totalHandovers", totalHandovers);
        performance.put("totalReturns", totalReturns);
        performance.put("totalMaintenance", totalMaintenance);
        performance.put("averageRating", averageRating);
        performance.put("activitySummary", activitySummary);
        return performance;
    }

    @Override
    public StaffSchedule createStaffSchedule(Integer staffId, Integer stationId, LocalDateTime shiftStart, LocalDateTime shiftEnd, String shiftType) {
        if (shiftStart == null || shiftEnd == null) {
            throw new IllegalArgumentException("Thời gian bắt đầu và kết thúc ca không được để trống");
        }
        if (!shiftStart.isBefore(shiftEnd)) {
            throw new IllegalArgumentException("Thời gian bắt đầu ca phải trước thời gian kết thúc ca");
        }
        if (shiftType == null || shiftType.trim().isEmpty()) {
            throw new IllegalArgumentException("Loại ca làm việc không được để trống");
        }

        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên #" + staffId));
        if (!UserRole.STAFF.equals(staff.getRole())) {
            throw new IllegalArgumentException("Người dùng #" + staffId + " không phải nhân viên trạm");
        }
        Station station = stationRepository.findById(stationId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trạm #" + stationId));

        boolean overlaps = staffScheduleRepository.findByStaffUserIdOrderByShiftStartDesc(staffId).stream()
                .anyMatch(existing -> existing.getShiftStart() != null && existing.getShiftEnd() != null
                        && shiftStart.isBefore(existing.getShiftEnd())
                        && shiftEnd.isAfter(existing.getShiftStart()));
        if (overlaps) {
            throw new IllegalStateException("Nhân viên đã có lịch làm việc trùng khung giờ này");
        }

        StaffSchedule schedule = new StaffSchedule();
        schedule.setStaff(staff);
        schedule.setStation(station);
        schedule.setShiftStart(shiftStart);
        schedule.setShiftEnd(shiftEnd);
        schedule.setShiftType(shiftType.trim());
        schedule.setCreatedAt(LocalDateTime.now());

        StaffSchedule saved = staffScheduleRepository.save(schedule);
        userService.logAudit(staff, "Scheduled " + shiftType.trim() + " shift at station #" + stationId);
        return saved;
    }

    @Override
    public Map<String, Object> getRevenueReport(Integer stationId, LocalDateTime from, LocalDateTime to) {
        if (from == null || to == null) {
            throw new RuntimeException("From date and to date are required");
        }
        if (from.isAfter(to)) {
            throw new RuntimeException("From date must be before or equal to to date");
        }
        if (from.isAfter(LocalDateTime.now())) {
            throw new RuntimeException("From date cannot be in the future");
        }

        // 1. Vehicle Rental Contracts (COMPLETED)
        List<Contract> allCompletedContracts = stationId != null
                ? contractRepository.findByStationStationIdAndStatusIn(stationId, List.of(ContractStatus.COMPLETED))
                : contractRepository.findByStatus(ContractStatus.COMPLETED);

        List<Contract> contracts = allCompletedContracts.stream()
                .filter(c -> c.getStartTime() != null && !c.getStartTime().isBefore(from) && !c.getStartTime().isAfter(to))
                .toList();

        BigDecimal rentalRevenue = contracts.stream()
                .map(Contract::getTotalPrice).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 2. Charging Station Bookings (COMPLETED)
        List<Booking> allCompletedBookings = stationId != null
                ? bookingRepository.findByStationStationIdAndBookingStatusIn(stationId, List.of(BookingStatus.COMPLETED))
                : bookingRepository.findByBookingStatus(BookingStatus.COMPLETED);

        List<Booking> chargingBookings = allCompletedBookings.stream()
                .filter(b -> b.getStartTime() != null && !b.getStartTime().isBefore(from) && !b.getStartTime().isAfter(to))
                .toList();

        BigDecimal chargingRevenue = chargingBookings.stream()
                .map(Booking::getTotalPrice).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalRevenue = rentalRevenue.add(chargingRevenue);
        int totalTransactions = contracts.size() + chargingBookings.size();
        BigDecimal averageRevenue = totalTransactions == 0
                ? BigDecimal.ZERO
                : totalRevenue.divide(BigDecimal.valueOf(totalTransactions), 2, RoundingMode.HALF_UP);

        Map<String, Object> report = new HashMap<>();
        report.put("totalRevenue", totalRevenue);
        report.put("rentalRevenue", rentalRevenue);
        report.put("chargingRevenue", chargingRevenue);
        report.put("totalContracts", contracts.size());
        report.put("totalChargingBookings", chargingBookings.size());
        report.put("totalBookings", totalTransactions);
        report.put("averageRevenue", averageRevenue);

        if (stationId == null) {
            List<Station> allStations = stationRepository.findAll();
            List<Map<String, Object>> topStations = allStations.stream()
                    .map(station -> {
                        List<Contract> stContracts = contracts.stream()
                                .filter(c -> c.getStation() != null && station.getStationId().equals(c.getStation().getStationId()))
                                .toList();
                        List<Booking> stBookings = chargingBookings.stream()
                                .filter(b -> b.getStation() != null && station.getStationId().equals(b.getStation().getStationId()))
                                .toList();
                        BigDecimal stRental = stContracts.stream().map(Contract::getTotalPrice).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
                        BigDecimal stCharging = stBookings.stream().map(Booking::getTotalPrice).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
                        BigDecimal stTotal = stRental.add(stCharging);
                        int stCount = stContracts.size() + stBookings.size();
                        BigDecimal stAvg = stCount == 0
                                ? BigDecimal.ZERO
                                : stTotal.divide(BigDecimal.valueOf(stCount), 2, RoundingMode.HALF_UP);

                        Map<String, Object> stationData = new HashMap<>();
                        stationData.put("stationId", station.getStationId());
                        stationData.put("name", station.getName());
                        stationData.put("revenue", stTotal);
                        stationData.put("rentalRevenue", stRental);
                        stationData.put("chargingRevenue", stCharging);
                        stationData.put("contracts", stContracts.size());
                        stationData.put("chargingBookings", stBookings.size());
                        stationData.put("bookings", stCount);
                        stationData.put("averageRevenue", stAvg);
                        return stationData;
                    })
                    .filter(s -> ((BigDecimal) s.get("revenue")).compareTo(BigDecimal.ZERO) > 0)
                    .sorted((a, b) -> ((BigDecimal) b.get("revenue")).compareTo((BigDecimal) a.get("revenue")))
                    .limit(5)
                    .toList();
            report.put("topStations", topStations);
        }

        return report;
    }

    @Override
    public Map<String, Object> getUtilizationReport(Integer stationId) {
        List<Vehicle> allVehicles = stationId != null
                ? vehicleRepository.findByStationStationId(stationId)
                : vehicleRepository.findAll();
        int available = (int) allVehicles.stream().filter(v -> v.getStatus() == VehicleStatus.AVAILABLE).count();
        int rented = (int) allVehicles.stream().filter(v -> v.getStatus() == VehicleStatus.RENTED).count();
        int maintenance = (int) allVehicles.stream().filter(v -> v.getStatus() == VehicleStatus.MAINTENANCE).count();

        Map<String, Object> utilization = new HashMap<>();
        utilization.put("stationId", stationId);
        utilization.put("totalVehicles", allVehicles.size());
        utilization.put("availableVehicles", available);
        utilization.put("utilizedVehicles", rented);
        utilization.put("maintenanceVehicles", maintenance);
        utilization.put("utilizationRate", calculateUtilizationRate(available, rented));
        return utilization;
    }

    @Override
    public Map<String, Object> getPeakHoursAnalysis(Integer stationId) {
        List<Contract> contracts = stationId != null
                ? contractRepository.findByStationStationId(stationId)
                : contractRepository.findAll();
        List<Booking> chargingBookings = stationId != null
                ? bookingRepository.findByStationStationId(stationId)
                : bookingRepository.findAll();

        Map<String, Long> hourlyDistribution = new HashMap<>();
        Map<java.time.DayOfWeek, Long> dayDistribution = new HashMap<>();
        contracts.stream()
                .filter(c -> c.getStartTime() != null)
                .forEach(c -> {
                    hourlyDistribution.merge(String.valueOf(c.getStartTime().getHour()), 1L, Long::sum);
                    dayDistribution.merge(c.getStartTime().getDayOfWeek(), 1L, Long::sum);
                });
        chargingBookings.stream()
                .filter(b -> b.getStartTime() != null)
                .forEach(b -> {
                    hourlyDistribution.merge(String.valueOf(b.getStartTime().getHour()), 1L, Long::sum);
                    dayDistribution.merge(b.getStartTime().getDayOfWeek(), 1L, Long::sum);
                });

        String peakHour = findPeakHour(hourlyDistribution);
        String peakHoursLabel = "N/A".equals(peakHour)
                ? "Chưa có dữ liệu"
                : String.format("%02d:00 - %02d:00", Integer.parseInt(peakHour), (Integer.parseInt(peakHour) + 1) % 24);
        String peakDaysLabel = dayDistribution.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(entry -> entry.getKey().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("vi-VN")))
                .orElse("Chưa có dữ liệu");

        long totalEvents = hourlyDistribution.values().stream().mapToLong(Long::longValue).sum();
        List<Map<String, Object>> hourlyBreakdown = hourlyDistribution.entrySet().stream()
                .sorted(Comparator.comparingInt(e -> Integer.parseInt(e.getKey())))
                .map(entry -> {
                    int hour = Integer.parseInt(entry.getKey());
                    long count = entry.getValue();
                    double pct = totalEvents == 0 ? 0.0 : Math.round((count * 1000.0) / totalEvents) / 10.0;
                    Map<String, Object> row = new HashMap<>();
                    row.put("hour", hour);
                    row.put("timeRange", String.format("%02d:00 - %02d:00", hour, (hour + 1) % 24));
                    row.put("bookings", count);
                    row.put("percentage", pct);
                    return row;
                })
                .toList();

        Map<String, Object> analysis = new HashMap<>();
        analysis.put("stationId", stationId);
        analysis.put("hourlyDistribution", hourlyDistribution);
        analysis.put("hourlyBreakdown", hourlyBreakdown);
        analysis.put("peakHour", peakHour);
        analysis.put("peakHours", peakHoursLabel);
        analysis.put("peakDays", peakDaysLabel);
        analysis.put("totalContracts", contracts.size());
        analysis.put("totalChargingBookings", chargingBookings.size());
        analysis.put("totalBookings", contracts.size() + chargingBookings.size());
        return analysis;
    }

    @Override
    public Map<String, Object> getDemandForecast(Integer stationId) {
        List<Contract> contracts = stationId != null
                ? contractRepository.findByStationStationId(stationId)
                : contractRepository.findAll();
        List<Booking> bookings = stationId != null
                ? bookingRepository.findByStationStationId(stationId)
                : bookingRepository.findAll();
        List<Vehicle> vehicles = stationId != null
                ? vehicleRepository.findByStationStationId(stationId)
                : vehicleRepository.findAll();

        long validContracts = contracts.stream()
                .filter(c -> c.getStatus() != ContractStatus.CANCELLED && c.getStatus() != ContractStatus.DENIED)
                .count();
        long validBookings = bookings.stream()
                .filter(b -> b.getBookingStatus() != BookingStatus.CANCELLED && b.getBookingStatus() != BookingStatus.NO_SHOW)
                .count();

        // Project next-cycle demand (+15% growth factor, minimum 1 if data exists)
        long historicalTotal = validContracts + validBookings;
        long predictedContracts = Math.round(validContracts * 1.15);
        long predictedBookings = Math.round(validBookings * 1.15);
        long predictedDemand = predictedContracts + predictedBookings;

        double confidence = historicalTotal >= 20 ? 0.88
                : historicalTotal >= 10 ? 0.78
                : historicalTotal >= 5 ? 0.68
                : 0.55;

        int rented = (int) vehicles.stream().filter(v -> v.getStatus() == VehicleStatus.RENTED).count();
        int available = (int) vehicles.stream().filter(v -> v.getStatus() == VehicleStatus.AVAILABLE).count();
        double utilRate = calculateUtilizationRate(available, rented);

        List<String> recommendations = new java.util.ArrayList<>();
        if (utilRate >= 70.0) {
            recommendations.add("Tỉ lệ sử dụng đội xe cao (" + String.format("%.1f", utilRate) + "%): nên điều phối thêm xe về trạm.");
        } else if (vehicles.isEmpty()) {
            recommendations.add("Chưa có xe được phân bổ tại khu vực này — cân nhắc bổ sung đội xe ban đầu.");
        } else {
            recommendations.add("Đội xe hiện đáp ứng tốt nhu cầu (tỉ lệ sử dụng " + String.format("%.1f", utilRate) + "%).");
        }
        if (predictedBookings > predictedContracts) {
            recommendations.add("Nhu cầu đặt trụ sạc tăng nhanh: ưu tiên bảo trì định kỳ trụ DC Fast và bổ sung nhân sự trực sạc.");
        } else {
            recommendations.add("Tập trung tối ưu thời gian bàn giao hợp đồng trực tiếp vào khung giờ cao điểm.");
        }

        double contractPct = predictedDemand == 0 ? 0.0 : Math.round((predictedContracts * 1000.0) / predictedDemand) / 10.0;
        double chargingPct = predictedDemand == 0 ? 0.0 : Math.round((predictedBookings * 1000.0) / predictedDemand) / 10.0;

        List<Map<String, Object>> segments = List.of(
                Map.of("segment", "Hợp đồng thuê xe trực tiếp", "demand", predictedContracts, "percentage", contractPct),
                Map.of("segment", "Booking trạm sạc điện", "demand", predictedBookings, "percentage", chargingPct)
        );

        Map<String, Object> forecast = new HashMap<>();
        forecast.put("stationId", stationId);
        forecast.put("predictedDemand", predictedDemand);
        forecast.put("confidence", confidence);
        forecast.put("utilizationRate", utilRate);
        forecast.put("demandBySegment", segments);
        forecast.put("recommendedActions", recommendations);
        return forecast;
    }

    private Double calculateUtilizationRate(int available, int rented) {
        int total = available + rented;
        return total == 0 ? 0.0 : (double) rented / total * 100;
    }

    private String findPeakHour(Map<String, Long> hourlyDistribution) {
        return hourlyDistribution.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("N/A");
    }
}
