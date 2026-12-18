package com.group7.evr.service.impl;

import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.ChargingWorkflowService;
import com.group7.evr.service.ContractService;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ContractServiceImpl implements ContractService {
    public static final long TURNOVER_BUFFER_MINUTES = 30L;
    private static final DateTimeFormatter SLOT_FORMATTER = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
    private static final Set<ContractStatus> ACTIVE_CONTRACT_STATUSES =
            Set.of(ContractStatus.PENDING, ContractStatus.ACTIVE);
    private static final BigDecimal DEFAULT_BASE_PRICE = new BigDecimal("250000");
    private static final BigDecimal DEPOSIT_RATE = new BigDecimal("0.30");
    private static final BigDecimal MIN_DEPOSIT = new BigDecimal("200000");
    private static final BigDecimal MAX_DEPOSIT = new BigDecimal("2000000");
    private static final int MAX_IMAGE_DATA_LENGTH = 2_000_000;

    private final ContractRepository contractRepository;
    private final BookingRepository bookingRepository;
    private final VehicleRepository vehicleRepository;
    private final PaymentRepository paymentRepository;
    private final VehicleConditionReportRepository reportRepository;
    private final VehicleDamageRepository vehicleDamageRepository;
    private final UserService userService;
    private final EmailService emailService;

    @Autowired(required = false)
    @Lazy
    private ChargingWorkflowService chargingWorkflowService;

    private String buildConflictMessage(List<Contract> conflicts) {
        if (conflicts == null || conflicts.isEmpty()) {
            return "Xe đã có hợp đồng thuê trong khoảng thời gian này.";
        }
        Contract first = conflicts.get(0);
        String start = first.getStartTime() != null ? first.getStartTime().format(SLOT_FORMATTER) : "N/A";
        String end = first.getEndTime() != null ? first.getEndTime().format(SLOT_FORMATTER) : "N/A";
        return String.format(
                "Xe đã có hợp đồng trùng (bao gồm %d phút đệm bàn giao/sạc pin) với khung giờ %s - %s. Vui lòng chọn khung giờ khác.",
                TURNOVER_BUFFER_MINUTES, start, end
        );
    }

    private BigDecimal calculateRentalPrice(Vehicle vehicle, LocalDateTime start, LocalDateTime end) {
        BigDecimal basePrice = Optional.ofNullable(vehicle.getModel())
                .map(Model::getBasePrice)
                .filter(price -> price.compareTo(BigDecimal.ZERO) > 0)
                .orElse(DEFAULT_BASE_PRICE);

        long minutes = Duration.between(start, end).toMinutes();
        long days = Math.max(1L, (long) Math.ceil(minutes / 1440.0));
        return basePrice.multiply(BigDecimal.valueOf(days));
    }

    private BigDecimal calculateDepositAmount(BigDecimal totalPrice) {
        if (totalPrice == null || totalPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return MIN_DEPOSIT;
        }
        BigDecimal raw = totalPrice.multiply(DEPOSIT_RATE);
        // Round to nearest 1,000 VND
        BigDecimal rounded = raw.divide(new BigDecimal("1000"), 0, java.math.RoundingMode.HALF_UP)
                .multiply(new BigDecimal("1000"));
        BigDecimal bounded = rounded.max(MIN_DEPOSIT).min(MAX_DEPOSIT);
        return bounded.min(totalPrice);
    }

    private PaymentMethod parsePaymentMethod(String methodName, PaymentMethod fallback) {
        if (methodName == null || methodName.isBlank()) {
            return fallback;
        }
        try {
            return PaymentMethod.valueOf(methodName.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private void validateSignatureOrImage(String value, String fieldLabel) {
        if (value == null || value.isBlank()) return;
        String trimmed = value.trim();
        if (trimmed.length() > MAX_IMAGE_DATA_LENGTH) {
            throw new IllegalArgumentException(fieldLabel + " vượt quá dung lượng tối đa cho phép.");
        }
        if (trimmed.startsWith("data:")) {
            if (!trimmed.startsWith("data:image/png;base64,")
                    && !trimmed.startsWith("data:image/jpeg;base64,")
                    && !trimmed.startsWith("data:image/jpg;base64,")
                    && !trimmed.startsWith("data:image/webp;base64,")) {
                throw new IllegalArgumentException(fieldLabel + " chỉ hỗ trợ định dạng ảnh PNG, JPG hoặc WEBP.");
            }
        } else if (trimmed.length() > 255) {
            throw new IllegalArgumentException(fieldLabel + " không hợp lệ.");
        }
    }

    @Override
    @Transactional
    public Contract createContract(Contract contract, User user) {
        return createContract(contract, user, null);
    }

    @Override
    @Transactional
    public Contract createContract(Contract contract, User user, String depositMethod) {
        if (contract.getStartTime() == null || contract.getEndTime() == null) {
            throw new IllegalArgumentException("Thời gian nhận xe và trả xe không được để trống");
        }
        if (!contract.getStartTime().isBefore(contract.getEndTime())) {
            throw new IllegalArgumentException("Thời gian nhận xe phải trước thời gian trả xe");
        }
        if (contract.getStartTime().isBefore(LocalDateTime.now().minusMinutes(5))) {
            throw new IllegalArgumentException("Thời gian nhận xe không được nằm trong quá khứ");
        }
        if (contract.getVehicle() == null || contract.getVehicle().getVehicleId() == null) {
            throw new IllegalArgumentException("Vui lòng chọn xe cần thuê");
        }

        Vehicle vehicle = vehicleRepository.findById(contract.getVehicle().getVehicleId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe"));
        Station vehicleStation = vehicle.getStation();
        Station requestStation = contract.getStation();
        if (vehicleStation == null && (requestStation == null || requestStation.getStationId() == null)) {
            throw new IllegalArgumentException("Xe chưa được gán cho trạm nào");
        }
        if (vehicleStation != null && requestStation != null
                && requestStation.getStationId() != null
                && !vehicleStation.getStationId().equals(requestStation.getStationId())) {
            throw new IllegalArgumentException("Xe không thuộc trạm đã chọn");
        }
        Station resolvedStation = vehicleStation != null ? vehicleStation : requestStation;

        if (vehicle.getStatus() != null && vehicle.getStatus().isBlockedFromBooking()) {
            throw new IllegalStateException("Xe hiện không đủ điều kiện cho thuê (trạng thái: " + vehicle.getStatus().getValue() + ")");
        }
        if (vehicleDamageRepository != null) {
            boolean hasUnsafeDamage = vehicleDamageRepository
                    .findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(vehicle.getVehicleId(), DamageStatus.RESOLVED)
                    .stream()
                    .anyMatch(d -> Boolean.TRUE.equals(d.getAffectsSafety()));
            if (hasUnsafeDamage) {
                throw new IllegalStateException("Xe hiện có hư hỏng nghiêm trọng ảnh hưởng đến an toàn vận hành và đang tạm ngừng cho thuê");
            }
        }

        List<Contract> conflicts = contractRepository.findConflictingContracts(
                vehicle.getVehicleId(),
                contract.getStartTime().minusMinutes(TURNOVER_BUFFER_MINUTES),
                contract.getEndTime().plusMinutes(TURNOVER_BUFFER_MINUTES),
                ACTIVE_CONTRACT_STATUSES
        );
        if (!conflicts.isEmpty()) {
            throw new IllegalStateException(buildConflictMessage(conflicts));
        }

        contract.setUser(user);
        contract.setVehicle(vehicle);
        contract.setStation(resolvedStation);
        contract.setTotalPrice(calculateRentalPrice(vehicle, contract.getStartTime(), contract.getEndTime()));
        if (resolvedStation != null && resolvedStation.getStationId() != null) {
            try {
                contract.setStaff(userService.getPrimaryStaffForStation(resolvedStation.getStationId()));
            } catch (RuntimeException ex) {
                log.info("No primary staff assigned yet for station {}; leaving contract staff null", resolvedStation.getStationId());
                contract.setStaff(null);
            }
        }
        contract.setStatus(ContractStatus.PENDING);
        contract.setCreatedAt(LocalDateTime.now());
        if (contract.getRenterSignature() != null && !contract.getRenterSignature().trim().isEmpty()) {
            validateSignatureOrImage(contract.getRenterSignature(), "Chữ ký khách hàng");
            contract.setRenterSignature(contract.getRenterSignature().trim());
            contract.setSignedAt(LocalDateTime.now());
        }
        if (contract.getContractImage() != null && !contract.getContractImage().trim().isEmpty()) {
            validateSignatureOrImage(contract.getContractImage(), "Ảnh hợp đồng");
            contract.setContractImage(contract.getContractImage().trim());
        }

        Contract saved = contractRepository.save(contract);

        // Automatically record held Deposit payment for pickup appointment
        BigDecimal depositAmount = calculateDepositAmount(saved.getTotalPrice());
        Payment deposit = new Payment();
        deposit.setContract(saved);
        deposit.setPaymentType(PaymentType.DEPOSIT);
        deposit.setMethod(parsePaymentMethod(depositMethod, PaymentMethod.E_WALLET));
        deposit.setAmount(depositAmount);
        deposit.setStatus(PaymentStatus.HELD);
        deposit.setPaymentDate(LocalDateTime.now());
        deposit.setTransactionRef("DEP-CT-" + (saved.getContractId() != null ? saved.getContractId() : 0)
                + "-" + (System.currentTimeMillis() % 10000));
        paymentRepository.save(deposit);

        userService.logAudit(user, "Created vehicle rental contract " + saved.getContractId()
                + " with held deposit " + depositAmount);
        try {
            emailService.sendContractConfirmation(saved);
        } catch (Exception ex) {
            log.warn("Could not send contract confirmation email for contract {}: {}", saved.getContractId(), ex.getMessage());
        }
        return saved;
    }

    @Override
    public Contract getContractById(Integer contractId) {
        return contractRepository.findById(contractId)
                .orElseThrow(() -> new RuntimeException("Contract not found: " + contractId));
    }

    @Override
    public List<Map<String, Object>> getVehicleBookedSlots(Integer vehicleId) {
        List<Contract> contracts = contractRepository
                .findByVehicleVehicleIdAndStatusInOrderByStartTimeAsc(vehicleId, ACTIVE_CONTRACT_STATUSES);

        return contracts.stream()
                .map(c -> {
                    Map<String, Object> slot = new HashMap<>();
                    slot.put("contractId", c.getContractId());
                    slot.put("startTime", c.getStartTime());
                    slot.put("endTime", c.getEndTime());
                    slot.put("status", c.getStatus() != null ? c.getStatus().name() : null);
                    return slot;
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public Contract checkInContract(Integer contractId, User user, User staff) {
        Contract contract = getContractById(contractId);
        ContractStatus current = contract.getStatus();
        if (ContractStatus.ACTIVE.equals(current)) {
            return contract;
        }
        if (ContractStatus.COMPLETED.equals(current) || ContractStatus.CANCELLED.equals(current) || ContractStatus.DENIED.equals(current)) {
            throw new IllegalStateException("Không thể bàn giao xe cho hợp đồng ở trạng thái " + current);
        }
        if (contract.getStartTime() != null && LocalDateTime.now().isBefore(contract.getStartTime())) {
            throw new IllegalStateException(
                    "Chưa đến thời gian nhận xe theo hợp đồng (bắt đầu lúc "
                            + contract.getStartTime().format(SLOT_FORMATTER)
                            + "). Nhân viên không được bàn giao xe trước giờ hẹn.");
        }

        contract.setStatus(ContractStatus.ACTIVE);
        contract.setStaff(staff);
        if (contract.getSignedAt() == null) {
            contract.setSignedAt(LocalDateTime.now());
        }

        Vehicle vehicle = contract.getVehicle();
        if (vehicle != null) {
            vehicle.setStatus(VehicleStatus.RENTED);
            vehicleRepository.save(vehicle);
        }

        userService.logAudit(user, "Activated & checked in contract " + contractId);
        return contractRepository.save(contract);
    }

    @Override
    @Transactional
    public Contract returnVehicle(Integer contractId, User user, User staff, Double batteryLevel) {
        Contract contract = getContractById(contractId);
        ContractStatus current = contract.getStatus();
        if (ContractStatus.COMPLETED.equals(current)) {
            return contract;
        }
        if (!ContractStatus.ACTIVE.equals(current)) {
            throw new IllegalStateException("Chỉ hợp đồng đang hoạt động (ACTIVE) mới có thể trả xe");
        }

        contract.setStatus(ContractStatus.COMPLETED);
        contract.setActualReturnTime(LocalDateTime.now());
        contract.setStaff(staff);

        Vehicle vehicle = contract.getVehicle();
        if (vehicle != null) {
            vehicle.setStatus(VehicleStatus.AVAILABLE);
            if (batteryLevel != null) {
                if (batteryLevel < 0 || batteryLevel > 100) {
                    throw new IllegalArgumentException("Mức pin phải từ 0 đến 100%");
                }
                vehicle.setBatteryLevel(BigDecimal.valueOf(batteryLevel));
            }
            vehicleRepository.save(vehicle);
        }

        // Record unified rental payment (including late fee if returned late) and refund any held deposit
        List<Payment> existingPayments = paymentRepository.findByContractContractId(contractId);
        boolean hasRentalPayment = existingPayments.stream()
                .anyMatch(p -> PaymentType.RENTAL_CONTRACT.equals(p.getPaymentType())
                        && PaymentStatus.SUCCESS.equals(p.getStatus()));
        if (!hasRentalPayment && contract.getTotalPrice() != null) {
            BigDecimal lateFee = calculateLateFee(contract, contract.getActualReturnTime());
            BigDecimal finalAmount = contract.getTotalPrice().add(lateFee);
            Payment payment = new Payment();
            payment.setContract(contract);
            payment.setPaymentType(PaymentType.RENTAL_CONTRACT);
            payment.setMethod(PaymentMethod.CASH);
            payment.setAmount(finalAmount);
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setPaymentDate(LocalDateTime.now());
            payment.setTransactionRef("TXN-CT-" + contractId);
            paymentRepository.save(payment);
        }
        for (Payment p : existingPayments) {
            if (PaymentType.DEPOSIT.equals(p.getPaymentType()) && PaymentStatus.HELD.equals(p.getStatus())) {
                p.setStatus(PaymentStatus.REFUNDED);
                p.setRefundDate(LocalDateTime.now());
                paymentRepository.save(p);
            }
        }

        // Auto-cancel any unused charging station registrations linked to this contract/vehicle upon return (Section IV.3 & XI)
        if (chargingWorkflowService != null) {
            try {
                chargingWorkflowService.cancelUnusedRegistrationsForVehicleReturn(contract, staff != null ? staff : user);
            } catch (Exception ex) {
                log.warn("Could not auto-cancel charging registrations on return for contract {}: {}", contractId, ex.getMessage());
            }
        }

        userService.logAudit(user, "Returned vehicle & completed contract " + contractId
                + (batteryLevel != null ? " (battery " + batteryLevel + "%)" : ""));
        return contractRepository.save(contract);
    }

    @Override
    public List<Contract> getUserContracts(Integer userId) {
        return contractRepository.findByUserUserId(userId);
    }

    @Override
    public Map<String, Object> getUserContractsWithFilters(Integer userId, String status, String fromDate, String toDate, int page, int size) {
        List<Contract> all = contractRepository.findByUserUserId(userId);
        ContractStatus statusEnum = (status != null && !status.trim().isEmpty()) ? ContractStatus.fromString(status) : null;

        List<Contract> filtered = all.stream()
                .filter(c -> statusEnum == null || c.getStatus() == statusEnum)
                .filter(c -> fromDate == null || fromDate.isBlank()
                        || (c.getStartTime() != null && c.getStartTime().toLocalDate().toString().compareTo(fromDate) >= 0))
                .filter(c -> toDate == null || toDate.isBlank()
                        || (c.getStartTime() != null && c.getStartTime().toLocalDate().toString().compareTo(toDate) <= 0))
                .sorted(Comparator.comparing(Contract::getContractId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        int safeSize = Math.max(1, size);
        int start = Math.max(0, page) * safeSize;
        int end = Math.min(start + safeSize, filtered.size());
        List<Contract> paged = start >= filtered.size() ? Collections.emptyList() : filtered.subList(start, end);

        Map<String, Object> response = new HashMap<>();
        response.put("contracts", paged);
        response.put("totalCount", filtered.size());
        response.put("page", page);
        response.put("size", safeSize);
        response.put("totalPages", (int) Math.ceil((double) filtered.size() / safeSize));
        return response;
    }

    @Override
    @Transactional
    public Contract modifyContract(Integer contractId, Contract updates, User actor) {
        Contract contract = getContractById(contractId);
        if (!ContractStatus.PENDING.equals(contract.getStatus())) {
            throw new IllegalStateException("Chỉ có thể chỉnh sửa hợp đồng đang chờ duyệt (PENDING)");
        }

        LocalDateTime newStart = updates.getStartTime() != null ? updates.getStartTime() : contract.getStartTime();
        LocalDateTime newEnd = updates.getEndTime() != null ? updates.getEndTime() : contract.getEndTime();
        if (newStart == null || newEnd == null || !newStart.isBefore(newEnd)) {
            throw new IllegalArgumentException("Thời gian nhận xe phải trước thời gian trả xe");
        }

        Vehicle targetVehicle = contract.getVehicle();
        if (updates.getVehicle() != null && updates.getVehicle().getVehicleId() != null
                && (targetVehicle == null || !updates.getVehicle().getVehicleId().equals(targetVehicle.getVehicleId()))) {
            targetVehicle = vehicleRepository.findById(updates.getVehicle().getVehicleId())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe"));
        }
        if (targetVehicle.getStatus() != null && targetVehicle.getStatus().isBlockedFromBooking()) {
            throw new IllegalStateException("Xe hiện không đủ điều kiện cho thuê (trạng thái: " + targetVehicle.getStatus().getValue() + ")");
        }

        List<Contract> conflicts = contractRepository.findConflictingContractsExcludingContract(
                targetVehicle.getVehicleId(),
                contractId,
                newStart.minusMinutes(TURNOVER_BUFFER_MINUTES),
                newEnd.plusMinutes(TURNOVER_BUFFER_MINUTES),
                ACTIVE_CONTRACT_STATUSES
        );
        if (!conflicts.isEmpty()) {
            throw new IllegalStateException(buildConflictMessage(conflicts));
        }

        contract.setStartTime(newStart);
        contract.setEndTime(newEnd);
        contract.setVehicle(targetVehicle);
        contract.setStation(targetVehicle.getStation());
        contract.setTotalPrice(calculateRentalPrice(targetVehicle, newStart, newEnd));
        userService.logAudit(actor, "Modified contract " + contractId);
        return contractRepository.save(contract);
    }

    @Override
    @Transactional
    public Contract cancelContract(Integer contractId, User actor) {
        Contract contract = getContractById(contractId);
        if (ContractStatus.COMPLETED.equals(contract.getStatus()) || ContractStatus.CANCELLED.equals(contract.getStatus())) {
            return contract;
        }
        ContractStatus previousStatus = contract.getStatus();
        contract.setStatus(ContractStatus.CANCELLED);
        if (ContractStatus.ACTIVE.equals(previousStatus) && contract.getVehicle() != null) {
            Vehicle vehicle = contract.getVehicle();
            vehicle.setStatus(VehicleStatus.AVAILABLE);
            vehicleRepository.save(vehicle);
        }
        List<Payment> existingPayments = paymentRepository.findByContractContractId(contractId);
        for (Payment p : existingPayments) {
            if (PaymentType.DEPOSIT.equals(p.getPaymentType()) && PaymentStatus.HELD.equals(p.getStatus())) {
                p.setStatus(PaymentStatus.REFUNDED);
                p.setRefundDate(LocalDateTime.now());
                paymentRepository.save(p);
            }
        }
        userService.logAudit(actor, "Cancelled contract " + contractId);
        return contractRepository.save(contract);
    }

    @Override
    @Transactional
    public Contract denyContract(Integer contractId, User staff, String reason) {
        Contract contract = getContractById(contractId);
        ContractStatus current = contract.getStatus();
        if (!ContractStatus.PENDING.equals(current)) {
            throw new IllegalStateException("Không thể từ chối hợp đồng ở trạng thái " + current);
        }
        if (staff.getStation() == null || contract.getStation() == null
                || !staff.getStation().getStationId().equals(contract.getStation().getStationId())) {
            throw new IllegalStateException("Nhân viên không thuộc trạm quản lý hợp đồng này");
        }

        contract.setStatus(ContractStatus.DENIED);
        contract.setStaff(staff);
        List<Payment> existingPayments = paymentRepository.findByContractContractId(contractId);
        for (Payment p : existingPayments) {
            if (PaymentType.DEPOSIT.equals(p.getPaymentType()) && PaymentStatus.HELD.equals(p.getStatus())) {
                p.setStatus(PaymentStatus.REFUNDED);
                p.setRefundDate(LocalDateTime.now());
                paymentRepository.save(p);
            }
        }
        Contract saved = contractRepository.save(contract);
        userService.logAudit(staff, "Denied contract " + contractId + (reason != null ? ": " + reason : ""));
        try {
            emailService.sendContractDenial(saved, reason);
        } catch (Exception ex) {
            log.warn("Failed to send contract denial email: {}", ex.getMessage());
        }
        return saved;
    }

    /**
     * Late return fee policy:
     * - <= 1 hour (0-60 min, incl. 30-60 min grace): 0 VND
     * - > 1 hour and < 2 hours (61-119 min): 50,000 VND
     * - >= 2 hours and <= 24 hours (120-1440 min): 100,000 VND (max within 24h)
     * - > 24 hours (> 1440 min): 200,000 VND (max over 24h)
     */
    BigDecimal calculateLateFee(Contract contract, LocalDateTime returnTime) {
        if (contract == null || contract.getEndTime() == null || returnTime == null) {
            return BigDecimal.ZERO;
        }
        long lateMinutes = Duration.between(contract.getEndTime(), returnTime).toMinutes();
        if (lateMinutes <= 60L) {
            return BigDecimal.ZERO;
        }
        if (lateMinutes < 120L) {
            return new BigDecimal("50000");
        }
        if (lateMinutes <= 1440L) {
            return new BigDecimal("100000");
        }
        return new BigDecimal("200000");
    }

    @Override
    @Transactional
    public Map<String, Object> settleContract(Integer contractId, User actor, String paymentMethod) {
        return settleContract(contractId, actor, paymentMethod, false);
    }

    @Override
    @Transactional
    public Map<String, Object> settleContract(Integer contractId, User actor, String paymentMethod, boolean applyDeposit) {
        Contract contract = getContractById(contractId);
        BigDecimal basePrice = contract.getTotalPrice() != null ? contract.getTotalPrice() : BigDecimal.ZERO;
        LocalDateTime returnTime = contract.getActualReturnTime() != null ? contract.getActualReturnTime() : LocalDateTime.now();
        BigDecimal lateFee = calculateLateFee(contract, returnTime);
        BigDecimal damageFee = BigDecimal.ZERO;
        BigDecimal energyFee = BigDecimal.ZERO;
        BigDecimal extraFees = lateFee.add(damageFee).add(energyFee);
        BigDecimal total = basePrice.add(extraFees);

        List<Payment> existingPayments = paymentRepository.findByContractContractId(contractId);
        List<Payment> rentalPayments = existingPayments.stream()
                .filter(p -> PaymentType.RENTAL_CONTRACT.equals(p.getPaymentType()))
                .toList();
        BigDecimal alreadyPaid = rentalPayments.stream()
                .filter(p -> PaymentStatus.SUCCESS.equals(p.getStatus()))
                .map(Payment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal alreadyDeductedDeposit = existingPayments.stream()
                .filter(p -> PaymentType.DEPOSIT.equals(p.getPaymentType())
                        && PaymentStatus.FULLY_DEDUCTED.equals(p.getStatus()))
                .map(Payment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal depositAppliedNow = BigDecimal.ZERO;
        BigDecimal remainingBeforeDeposit = total.subtract(alreadyPaid).subtract(alreadyDeductedDeposit).max(BigDecimal.ZERO);

        if (applyDeposit && remainingBeforeDeposit.compareTo(BigDecimal.ZERO) > 0) {
            Payment heldDeposit = existingPayments.stream()
                    .filter(p -> PaymentType.DEPOSIT.equals(p.getPaymentType())
                            && PaymentStatus.HELD.equals(p.getStatus())
                            && p.getAmount() != null
                            && p.getAmount().compareTo(BigDecimal.ZERO) > 0)
                    .findFirst()
                    .orElse(null);
            if (heldDeposit != null) {
                depositAppliedNow = heldDeposit.getAmount().min(remainingBeforeDeposit);
                heldDeposit.setStatus(PaymentStatus.FULLY_DEDUCTED);
                paymentRepository.save(heldDeposit);
            }
        }

        BigDecimal totalDepositApplied = alreadyDeductedDeposit.add(depositAppliedNow);
        BigDecimal remainingDue = remainingBeforeDeposit.subtract(depositAppliedNow).max(BigDecimal.ZERO);

        Payment savedPayment = null;
        boolean alreadySettled = remainingBeforeDeposit.compareTo(BigDecimal.ZERO) <= 0;

        if (!alreadySettled && remainingDue.compareTo(BigDecimal.ZERO) > 0) {
            PaymentMethod method = PaymentMethod.E_WALLET;
            if (paymentMethod != null && !paymentMethod.isBlank()) {
                try {
                    method = PaymentMethod.valueOf(paymentMethod.trim().toUpperCase());
                } catch (IllegalArgumentException ignored) {
                    method = PaymentMethod.E_WALLET;
                }
            }

            Payment payment = new Payment();
            payment.setContract(contract);
            payment.setPaymentType(PaymentType.RENTAL_CONTRACT);
            payment.setMethod(method);
            payment.setAmount(remainingDue);
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setPaymentDate(LocalDateTime.now());
            payment.setTransactionRef("TXN-CT-" + contractId + "-" + System.currentTimeMillis() % 10000);
            savedPayment = paymentRepository.save(payment);
            userService.logAudit(actor, "Settled contract " + contractId + " (depositApplied=" + depositAppliedNow + ", remainingPaid=" + remainingDue + ")");
        } else if (!rentalPayments.isEmpty()) {
            savedPayment = rentalPayments.get(rentalPayments.size() - 1);
        }

        Map<String, Object> settlement = new HashMap<>();
        settlement.put("contractId", contractId);
        settlement.put("basePrice", basePrice);
        settlement.put("lateFee", lateFee);
        settlement.put("damageFee", damageFee);
        settlement.put("energyFee", energyFee);
        settlement.put("extraFees", extraFees);
        settlement.put("total", total);
        settlement.put("alreadyPaid", alreadyPaid);
        settlement.put("depositApplied", totalDepositApplied);
        settlement.put("remainingDue", remainingDue);
        settlement.put("alreadySettled", alreadySettled);
        settlement.put("payment", savedPayment);
        return settlement;
    }

    @Override
    public List<Contract> getCheckInQueue(Integer staffId) {
        return getContractsForStaff(staffId, List.of(ContractStatus.PENDING, ContractStatus.DENIED));
    }

    @Override
    public List<Contract> getReturnQueue(Integer staffId) {
        return getContractsForStaff(staffId, List.of(ContractStatus.ACTIVE));
    }

    private List<Contract> getContractsForStaff(Integer staffId, List<ContractStatus> statuses) {
        User staff = userService.getUserById(staffId);
        if (!UserRole.STAFF.equals(staff.getRole())) {
            throw new RuntimeException("User is not a staff member");
        }
        if (staff.getStation() == null || staff.getStation().getStationId() == null) {
            throw new RuntimeException("Staff is not assigned to a station");
        }
        return contractRepository.findByStationStationIdAndStatusIn(staff.getStation().getStationId(), statuses);
    }

    @Override
    public Map<String, Object> getStaffContractsWithDetails(Integer staffId) {
        User staff = userService.getUserById(staffId);
        if (!UserRole.STAFF.equals(staff.getRole())) {
            throw new RuntimeException("User is not a staff member");
        }
        if (staff.getStation() == null || staff.getStation().getStationId() == null) {
            throw new RuntimeException("Staff is not assigned to a station");
        }

        List<Contract> contracts = contractRepository.findByStationStationId(staff.getStation().getStationId())
                .stream()
                .filter(c -> !ContractStatus.CANCELLED.equals(c.getStatus()))
                .toList();

        List<Map<String, Object>> items = new ArrayList<>();
        for (Contract c : contracts) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("contract", c);
            entry.put("handoverReports", reportRepository.findByContractContractIdOrderByReportTimeAsc(c.getContractId()));
            entry.put("payments", paymentRepository.findByContractContractId(c.getContractId()));
            items.add(entry);
        }

        Map<String, Object> response = new HashMap<>();
        response.put("contracts", items);
        return response;
    }

    @Override
    public Map<String, Object> getAllContractsForAdmin(Integer stationId, String status) {
        List<Contract> all = stationId != null
                ? contractRepository.findByStationStationId(stationId)
                : contractRepository.findAll();

        ContractStatus parsedStatus = null;
        if (status != null && !status.trim().isEmpty()) {
            try {
                parsedStatus = ContractStatus.fromString(status.trim());
            } catch (IllegalArgumentException ignored) {
                parsedStatus = null;
            }
        }
        final ContractStatus filterStatus = parsedStatus;

        List<Contract> filtered = all.stream()
                .filter(c -> filterStatus == null || filterStatus.equals(c.getStatus()))
                .sorted((a, b) -> {
                    LocalDateTime ta = a.getCreatedAt() != null ? a.getCreatedAt() : a.getStartTime();
                    LocalDateTime tb = b.getCreatedAt() != null ? b.getCreatedAt() : b.getStartTime();
                    if (ta != null && tb != null) {
                        int cmp = tb.compareTo(ta);
                        if (cmp != 0) return cmp;
                    }
                    return Integer.compare(
                            b.getContractId() != null ? b.getContractId() : 0,
                            a.getContractId() != null ? a.getContractId() : 0
                    );
                })
                .toList();

        long pendingCount = all.stream().filter(c -> ContractStatus.PENDING.equals(c.getStatus())).count();
        long activeCount = all.stream().filter(c -> ContractStatus.ACTIVE.equals(c.getStatus())).count();
        long completedCount = all.stream().filter(c -> ContractStatus.COMPLETED.equals(c.getStatus())).count();

        Map<String, Object> response = new HashMap<>();
        response.put("contracts", filtered);
        response.put("totalCount", all.size());
        response.put("pendingCount", pendingCount);
        response.put("activeCount", activeCount);
        response.put("completedCount", completedCount);
        return response;
    }

    @Override
    public Map<String, Object> getContractFullDetails(Integer contractId) {
        Contract contract = getContractById(contractId);
        List<Payment> payments = paymentRepository.findByContractContractId(contractId);
        BigDecimal paidAmount = payments.stream()
                .filter(p -> PaymentStatus.SUCCESS.equals(p.getStatus())
                        || (PaymentType.DEPOSIT.equals(p.getPaymentType()) && PaymentStatus.FULLY_DEDUCTED.equals(p.getStatus())))
                .map(Payment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean settled = contract.getTotalPrice() != null
                && paidAmount.compareTo(contract.getTotalPrice()) >= 0;

        Payment depositPayment = payments.stream()
                .filter(p -> PaymentType.DEPOSIT.equals(p.getPaymentType()))
                .reduce((first, second) -> second)
                .orElse(null);

        Map<String, Object> response = new HashMap<>();
        response.put("contract", contract);
        response.put("handoverReports", reportRepository.findByContractContractIdOrderByReportTimeAsc(contractId));
        response.put("payments", payments);
        response.put("depositPayment", depositPayment);
        response.put("paidAmount", paidAmount);
        response.put("settled", settled);
        return response;
    }

    @Override
    public Map<String, Object> getUserAnalytics(Integer userId) {
        List<Contract> contracts = getUserContracts(userId);
        List<Booking> chargingBookings = bookingRepository.findByUserUserId(userId);

        BigDecimal rentalCost = contracts.stream()
                .map(Contract::getTotalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal chargingCost = chargingBookings.stream()
                .map(b -> b.getTotalPrice() != null ? b.getTotalPrice() : (b.getEstimatedPrice() != null ? b.getEstimatedPrice() : BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> stats = new HashMap<>();
        stats.put("totalContracts", contracts.size());
        stats.put("totalChargingBookings", chargingBookings.size());
        stats.put("totalBookings", contracts.size() + chargingBookings.size());
        stats.put("rentalCost", rentalCost);
        stats.put("chargingCost", chargingCost);
        stats.put("totalCost", rentalCost.add(chargingCost));
        return stats;
    }

    @Override
    public Map<String, Object> getAdvancedUserAnalytics(Integer userId) {
        List<Contract> contracts = getUserContracts(userId);
        List<Booking> chargingBookings = bookingRepository.findByUserUserId(userId);

        Map<String, Long> peakHours = contracts.stream()
                .filter(c -> c.getStartTime() != null)
                .collect(Collectors.groupingBy(
                        c -> {
                            int hour = c.getStartTime().getHour();
                            return (hour >= 7 && hour <= 9) || (hour >= 17 && hour <= 19) ? "Peak" : "Off-Peak";
                        },
                        Collectors.counting()
                ));

        BigDecimal totalDistance = contracts.stream()
                .filter(c -> c.getVehicle() != null && c.getVehicle().getMileage() != null)
                .map(c -> c.getVehicle().getMileage())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal rentalSpending = contracts.stream()
                .map(Contract::getTotalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal chargingSpending = chargingBookings.stream()
                .map(b -> b.getTotalPrice() != null ? b.getTotalPrice() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, BigDecimal> spendingCategories = new HashMap<>();
        spendingCategories.put("rental", rentalSpending);
        spendingCategories.put("charging", chargingSpending);
        spendingCategories.put("fees", BigDecimal.ZERO);

        Map<String, Object> analytics = new HashMap<>();
        analytics.put("peakHours", peakHours);
        analytics.put("totalDistance", totalDistance);
        analytics.put("spendingCategories", spendingCategories);
        analytics.put("totalContracts", contracts.size());
        analytics.put("totalChargingBookings", chargingBookings.size());
        analytics.put("totalBookings", contracts.size());
        return analytics;
    }
}
