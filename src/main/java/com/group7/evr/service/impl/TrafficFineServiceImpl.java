package com.group7.evr.service.impl;

import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Model;
import com.group7.evr.entity.TrafficFine;
import com.group7.evr.entity.User;
import com.group7.evr.entity.Vehicle;
import com.group7.evr.enums.ContractStatus;
import com.group7.evr.enums.TrafficFineStatus;
import com.group7.evr.repository.ContractRepository;
import com.group7.evr.repository.TrafficFineRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.service.TrafficFineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class TrafficFineServiceImpl implements TrafficFineService {

    private final TrafficFineRepository fineRepository;
    private final ContractRepository contractRepository;
    private final UserRepository userRepository;

    private static final DateTimeFormatter CODE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> lookupContractByPlateAndTime(String plateNumber, LocalDateTime violationTime) {
        if (plateNumber == null || plateNumber.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập biển số xe để tra cứu.");
        }
        if (violationTime == null) {
            throw new IllegalArgumentException("Vui lòng nhập thời điểm vi phạm.");
        }

        String normalizedPlate = plateNumber.trim().toUpperCase();

        List<Contract> candidates = contractRepository.findAll().stream()
                .filter(c -> c.getVehicle() != null
                        && c.getVehicle().getPlateNumber() != null
                        && normalizedPlate.equals(c.getVehicle().getPlateNumber().trim().toUpperCase())
                        && c.getStatus() != ContractStatus.CANCELLED)
                .toList();

        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy hợp đồng nào cho biển số " + normalizedPlate + ".");
        }

        Contract exactMatch = null;
        for (Contract c : candidates) {
            LocalDateTime start = c.getStartTime();
            LocalDateTime end = c.getActualReturnTime() != null ? c.getActualReturnTime() : c.getEndTime();
            if (start != null && end != null
                    && !violationTime.isBefore(start)
                    && !violationTime.isAfter(end)) {
                exactMatch = c;
                break;
            }
        }

        Contract chosen;
        boolean exact;
        if (exactMatch != null) {
            chosen = exactMatch;
            exact = true;
        } else {
            chosen = candidates.stream()
                    .filter(c -> c.getStatus() == ContractStatus.ACTIVE || c.getStatus() == ContractStatus.COMPLETED)
                    .max(Comparator.comparing(c -> c.getStartTime() != null ? c.getStartTime() : LocalDateTime.MIN))
                    .orElse(candidates.get(0));
            exact = false;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contractId", chosen.getContractId());
        result.put("plateNumber", chosen.getVehicle().getPlateNumber());
        result.put("vehicleName", resolveVehicleName(chosen.getVehicle()));
        result.put("customerId", chosen.getUser() != null ? chosen.getUser().getUserId() : null);
        result.put("customerName", chosen.getUser() != null ? chosen.getUser().getName() : null);
        result.put("customerEmail", chosen.getUser() != null ? chosen.getUser().getEmail() : null);
        result.put("customerPhone", chosen.getUser() != null ? chosen.getUser().getPhone() : null);
        result.put("startTime", chosen.getStartTime());
        result.put("endTime", chosen.getEndTime());
        result.put("actualReturnTime", chosen.getActualReturnTime());
        result.put("status", chosen.getStatus() != null ? chosen.getStatus().name() : null);
        result.put("exactMatch", exact);
        return result;
    }

    @Override
    public Map<String, Object> createTrafficFine(Integer staffId, Map<String, Object> payload) {
        if (staffId == null) {
            throw new IllegalArgumentException("Thiếu thông tin nhân viên lập phiếu.");
        }
        Integer contractId = extractInteger(payload, "contractId");
        String violationTimeStr = extractString(payload, "violationTime");
        String violationLocation = extractString(payload, "violationLocation");
        String violationType = extractString(payload, "violationType");
        BigDecimal fineAmount = extractBigDecimal(payload, "fineAmount");

        if (contractId == null) {
            throw new IllegalArgumentException("Vui lòng chọn hợp đồng liên quan.");
        }
        if (violationTimeStr == null || violationTimeStr.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập thời điểm vi phạm.");
        }
        if (violationLocation == null || violationLocation.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập địa điểm bị phạt nguội.");
        }
        if (violationType == null || violationType.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập hành vi vi phạm.");
        }
        if (fineAmount == null || fineAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Số tiền phạt phải lớn hơn 0.");
        }

        LocalDateTime violationTime = parseDateTime(violationTimeStr, "Thời điểm vi phạm không hợp lệ.");
        LocalDateTime dueDate = null;
        String dueDateStr = extractString(payload, "dueDate");
        if (dueDateStr != null && !dueDateStr.isBlank()) {
            dueDate = parseDateTime(dueDateStr, "Hạn nộp phạt không hợp lệ.");
        }

        Contract contract = contractRepository.findById(contractId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + contractId));
        Vehicle vehicle = contract.getVehicle();
        User customer = contract.getUser();
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên #" + staffId));

        if (vehicle == null || customer == null) {
            throw new IllegalStateException("Hợp đồng thiếu thông tin xe hoặc khách hàng.");
        }

        String authority = extractString(payload, "authority");
        if (authority == null || authority.isBlank()) {
            authority = "Phòng CSGT Công an TP. Đà Nẵng";
        }

        TrafficFine fine = TrafficFine.builder()
                .fineCode(generateFineCode())
                .contract(contract)
                .vehicle(vehicle)
                .customer(customer)
                .staff(staff)
                .violationTime(violationTime)
                .violationLocation(violationLocation.trim())
                .violationType(violationType.trim())
                .authority(authority.trim())
                .fineAmount(fineAmount)
                .dueDate(dueDate)
                .evidenceImage(extractString(payload, "evidenceImage"))
                .notes(extractString(payload, "notes"))
                .status(TrafficFineStatus.PENDING)
                .customerRead(false)
                .build();

        TrafficFine saved = fineRepository.save(fine);
        return toDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllFines(String status) {
        List<TrafficFine> fines;
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            TrafficFineStatus parsed = TrafficFineStatus.valueOf(status.trim().toUpperCase());
            fines = fineRepository.findByStatusOrderByCreatedAtDesc(parsed);
        } else {
            fines = fineRepository.findAllByOrderByCreatedAtDesc();
        }
        return fines.stream().map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getCustomerFines(Integer customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu mã khách hàng.");
        }
        return fineRepository.findByCustomerUserIdOrderByCreatedAtDesc(customerId).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getCustomerFineSummary(Integer customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu mã khách hàng.");
        }
        List<TrafficFine> all = fineRepository.findByCustomerUserIdOrderByCreatedAtDesc(customerId);
        List<TrafficFine> pending = all.stream()
                .filter(f -> f.getStatus() == TrafficFineStatus.PENDING)
                .toList();

        long unreadCount = pending.stream()
                .filter(f -> !Boolean.TRUE.equals(f.getCustomerRead()))
                .count();
        BigDecimal totalPendingAmount = pending.stream()
                .map(TrafficFine::getFineAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Map<String, Object>> latestPending = pending.stream()
                .limit(3)
                .map(this::toDto)
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", all.size());
        summary.put("pendingCount", pending.size());
        summary.put("unreadCount", unreadCount);
        summary.put("totalPendingAmount", totalPendingAmount);
        summary.put("latestPendingFines", latestPending);
        return summary;
    }

    @Override
    public Map<String, Object> markFineAsRead(Integer fineId, Integer customerId) {
        TrafficFine fine = fineRepository.findById(fineId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phiếu phạt nguội #" + fineId));
        if (fine.getCustomer() == null || !Objects.equals(fine.getCustomer().getUserId(), customerId)) {
            throw new IllegalStateException("Bạn không có quyền truy cập phiếu phạt nguội này.");
        }
        if (!Boolean.TRUE.equals(fine.getCustomerRead())) {
            fine.setCustomerRead(true);
            fine = fineRepository.save(fine);
        }
        return toDto(fine);
    }

    @Override
    public Map<String, Object> payFineByCustomer(Integer fineId, Integer customerId, String paymentMethod) {
        TrafficFine fine = fineRepository.findById(fineId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phiếu phạt nguội #" + fineId));
        if (fine.getCustomer() == null || !Objects.equals(fine.getCustomer().getUserId(), customerId)) {
            throw new IllegalStateException("Bạn không có quyền thanh toán phiếu phạt nguội này.");
        }
        if (fine.getStatus() != TrafficFineStatus.PENDING) {
            throw new IllegalStateException("Phiếu phạt nguội này không còn ở trạng thái chờ thanh toán.");
        }
        String method = (paymentMethod == null || paymentMethod.isBlank()) ? "VNPAY" : paymentMethod.trim().toUpperCase();
        fine.setStatus(TrafficFineStatus.PAID);
        fine.setPaymentMethod(method);
        fine.setPaidAt(LocalDateTime.now());
        fine.setCustomerRead(true);
        return toDto(fineRepository.save(fine));
    }

    @Override
    public Map<String, Object> updateFineStatus(Integer fineId, Integer staffId, String status,
                                                String paymentMethod, String notes) {
        TrafficFine fine = fineRepository.findById(fineId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phiếu phạt nguội #" + fineId));
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("Vui lòng chọn trạng thái cập nhật.");
        }
        TrafficFineStatus newStatus = TrafficFineStatus.valueOf(status.trim().toUpperCase());
        fine.setStatus(newStatus);
        if (paymentMethod != null && !paymentMethod.isBlank()) {
            fine.setPaymentMethod(paymentMethod.trim().toUpperCase());
        }
        if (notes != null && !notes.isBlank()) {
            fine.setNotes(notes.trim());
        }
        if (newStatus == TrafficFineStatus.PAID || newStatus == TrafficFineStatus.DEDUCTED) {
            fine.setPaidAt(LocalDateTime.now());
            if (newStatus == TrafficFineStatus.DEDUCTED && (fine.getPaymentMethod() == null || fine.getPaymentMethod().isBlank())) {
                fine.setPaymentMethod("DEPOSIT_DEDUCTION");
            }
        }
        return toDto(fineRepository.save(fine));
    }

    private Map<String, Object> toDto(TrafficFine f) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("fineId", f.getFineId());
        dto.put("fineCode", f.getFineCode());
        dto.put("contractId", f.getContract() != null ? f.getContract().getContractId() : null);
        dto.put("vehicleId", f.getVehicle() != null ? f.getVehicle().getVehicleId() : null);
        dto.put("plateNumber", f.getVehicle() != null ? f.getVehicle().getPlateNumber() : null);
        dto.put("vehicleName", resolveVehicleName(f.getVehicle()));
        dto.put("customerId", f.getCustomer() != null ? f.getCustomer().getUserId() : null);
        dto.put("customerName", f.getCustomer() != null ? f.getCustomer().getName() : null);
        dto.put("customerEmail", f.getCustomer() != null ? f.getCustomer().getEmail() : null);
        dto.put("customerPhone", f.getCustomer() != null ? f.getCustomer().getPhone() : null);
        dto.put("staffId", f.getStaff() != null ? f.getStaff().getUserId() : null);
        dto.put("staffName", f.getStaff() != null ? f.getStaff().getName() : null);
        dto.put("violationTime", f.getViolationTime());
        dto.put("violationLocation", f.getViolationLocation());
        dto.put("violationType", f.getViolationType());
        dto.put("authority", f.getAuthority());
        dto.put("fineAmount", f.getFineAmount());
        dto.put("dueDate", f.getDueDate());
        dto.put("evidenceImage", f.getEvidenceImage());
        dto.put("notes", f.getNotes());
        dto.put("status", f.getStatus() != null ? f.getStatus().name() : null);
        dto.put("customerRead", Boolean.TRUE.equals(f.getCustomerRead()));
        dto.put("paidAt", f.getPaidAt());
        dto.put("paymentMethod", f.getPaymentMethod());
        dto.put("createdAt", f.getCreatedAt());
        return dto;
    }

    private String resolveVehicleName(Vehicle v) {
        if (v == null) return "";
        Model m = v.getModel();
        if (m == null) return v.getPlateNumber() != null ? v.getPlateNumber() : "";
        String brand = m.getBrand() != null ? m.getBrand() : "";
        String name = m.getModelName() != null ? m.getModelName() : "";
        return (brand + " " + name).trim();
    }

    private String generateFineCode() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return "PN-" + LocalDate.now().format(CODE_DATE_FORMAT) + "-" + suffix;
    }

    private LocalDateTime parseDateTime(String raw, String errMsg) {
        try {
            String trimmed = raw.trim();
            if (trimmed.length() == 16) {
                trimmed = trimmed + ":00";
            }
            return LocalDateTime.parse(trimmed);
        } catch (Exception e) {
            throw new IllegalArgumentException(errMsg);
        }
    }

    private Integer extractInteger(Map<String, Object> map, String key) {
        if (map == null || map.get(key) == null) return null;
        Object val = map.get(key);
        if (val instanceof Number n) return n.intValue();
        String s = val.toString().trim();
        return s.isEmpty() ? null : Integer.parseInt(s);
    }

    private BigDecimal extractBigDecimal(Map<String, Object> map, String key) {
        if (map == null || map.get(key) == null) return null;
        Object val = map.get(key);
        if (val instanceof BigDecimal bd) return bd;
        if (val instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        String s = val.toString().trim();
        return s.isEmpty() ? null : new BigDecimal(s);
    }

    private String extractString(Map<String, Object> map, String key) {
        if (map == null || map.get(key) == null) return null;
        return map.get(key).toString();
    }
}
