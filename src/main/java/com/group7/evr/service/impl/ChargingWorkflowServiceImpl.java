package com.group7.evr.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.ChargingPortService;
import com.group7.evr.service.ChargingWorkflowService;
import com.group7.evr.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChargingWorkflowServiceImpl implements ChargingWorkflowService {

    public static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter SLOT_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
    private static final DateTimeFormatter CODE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final Set<BookingStatus> ACTIVE_SLOT_STATUSES = Set.of(
            BookingStatus.PENDING,
            BookingStatus.PENDING_PAYMENT,
            BookingStatus.CONFIRMED,
            BookingStatus.CHECKED_IN,
            BookingStatus.CHARGING,
            BookingStatus.IN_PROGRESS
    );

    private static final Set<BookingStatus> UNUSED_CANCELABLE_ON_RETURN = Set.of(
            BookingStatus.PENDING,
            BookingStatus.PENDING_PAYMENT,
            BookingStatus.CONFIRMED,
            BookingStatus.CHECKED_IN
    );

    private static final Set<ChargingPortStatus> UNAVAILABLE_PORT_STATUSES = Set.of(
            ChargingPortStatus.MAINTENANCE,
            ChargingPortStatus.REPAIRING,
            ChargingPortStatus.SUSPENDED,
            ChargingPortStatus.OFFLINE
    );

    private final ChargingPolicyConfigRepository policyRepository;
    private final BookingRepository bookingRepository;
    private final ChargingPortRepository chargingPortRepository;
    private final StationRepository stationRepository;
    private final ContractRepository contractRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final ChargingViolationLogRepository violationRepository;
    private final ChargingAuditLogRepository auditRepository;
    private final ChargingPortService chargingPortService;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    private LocalDateTime nowVn() {
        return LocalDateTime.now(VIETNAM_ZONE);
    }

    // ==================== 1. POLICY MANAGEMENT ====================

    @Override
    @Transactional
    public ChargingPolicyConfig getActivePolicy() {
        return policyRepository.findByPolicyKey("DEFAULT").orElseGet(() -> {
            ChargingPolicyConfig cfg = new ChargingPolicyConfig();
            cfg.setPolicyKey("DEFAULT");
            cfg.setCreatedAt(nowVn());
            cfg.setUpdatedAt(nowVn());
            return policyRepository.save(cfg);
        });
    }

    @Override
    @Transactional
    public ChargingPolicyConfig updatePolicy(Integer adminId, Map<String, Object> updates) {
        User admin = userService.getUserById(adminId);
        if (admin.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Admin mới có quyền cập nhật chính sách trạm sạc");
        }
        ChargingPolicyConfig policy = getActivePolicy();
        String beforeJson = toJsonSafe(policy);

        if (updates.get("slotHoldMinutes") != null) {
            int v = toInt(updates.get("slotHoldMinutes"), 5);
            if (v < 1 || v > 60) throw new IllegalArgumentException("Thời gian giữ slot tạm phải từ 1 đến 60 phút");
            policy.setSlotHoldMinutes(v);
        }
        if (updates.get("chargingEfficiency") != null) {
            BigDecimal v = toDecimal(updates.get("chargingEfficiency"));
            if (v.compareTo(new BigDecimal("0.50")) < 0 || v.compareTo(BigDecimal.ONE) > 0) {
                throw new IllegalArgumentException("Hiệu suất sạc phải nằm trong khoảng 0.50 đến 1.00");
            }
            policy.setChargingEfficiency(v);
        }
        if (updates.get("maxCurrentBatteryPercent") != null) {
            BigDecimal v = toDecimal(updates.get("maxCurrentBatteryPercent"));
            if (v.compareTo(new BigDecimal("10")) < 0 || v.compareTo(new BigDecimal("95")) > 0) {
                throw new IllegalArgumentException("Ngưỡng pin hiện tại tối đa phải từ 10% đến 95%");
            }
            policy.setMaxCurrentBatteryPercent(v);
        }
        if (updates.get("maxDurationBufferMinutes") != null) {
            int v = toInt(updates.get("maxDurationBufferMinutes"), 15);
            if (v < 0 || v > 60) throw new IllegalArgumentException("Thời lượng cộng thêm tối đa phải từ 0 đến 60 phút");
            policy.setMaxDurationBufferMinutes(v);
        }
        if (updates.get("durationStepMinutes") != null) {
            int v = toInt(updates.get("durationStepMinutes"), 15);
            if (v != 15 && v != 30) throw new IllegalArgumentException("Bước làm tròn thời lượng hỗ trợ 15 hoặc 30 phút");
            policy.setDurationStepMinutes(v);
        }
        if (updates.get("defaultOvertimeGraceMinutes") != null) {
            int v = toInt(updates.get("defaultOvertimeGraceMinutes"), 15);
            if (v < 0 || v > 60) throw new IllegalArgumentException("Thời gian ân hạn quá giờ phải từ 0 đến 60 phút");
            policy.setDefaultOvertimeGraceMinutes(v);
        }
        if (updates.get("lateArrivalGraceMinutes") != null) {
            int v = toInt(updates.get("lateArrivalGraceMinutes"), 5);
            if (v < 0 || v > 60) throw new IllegalArgumentException("Thời gian ân hạn đến muộn phải từ 0 đến 60 phút");
            policy.setLateArrivalGraceMinutes(v);
        }
        if (updates.get("noShowGraceMinutes") != null) {
            int v = toInt(updates.get("noShowGraceMinutes"), 15);
            if (v < 5 || v > 120) throw new IllegalArgumentException("Thời gian chờ trước khi tính No-show phải từ 5 đến 120 phút");
            policy.setNoShowGraceMinutes(v);
        }
        if (updates.get("defaultLateArrivalFeePerMinute") != null) {
            BigDecimal v = toDecimal(updates.get("defaultLateArrivalFeePerMinute"));
            if (v.compareTo(BigDecimal.ZERO) < 0) throw new IllegalArgumentException("Mức khấu trừ đến muộn/phút không hợp lệ");
            policy.setDefaultLateArrivalFeePerMinute(v);
        }
        if (updates.get("fullRefundBeforeMinutes") != null) {
            policy.setFullRefundBeforeMinutes(Math.max(0, toInt(updates.get("fullRefundBeforeMinutes"), 120)));
        }
        if (updates.get("partialRefundBeforeMinutes") != null) {
            policy.setPartialRefundBeforeMinutes(Math.max(0, toInt(updates.get("partialRefundBeforeMinutes"), 30)));
        }
        if (updates.get("partialRefundRate") != null) {
            BigDecimal v = toDecimal(updates.get("partialRefundRate"));
            if (v.compareTo(BigDecimal.ZERO) < 0 || v.compareTo(BigDecimal.ONE) > 0) {
                throw new IllegalArgumentException("Tỷ lệ hoàn một phần phải trong khoảng 0 đến 1");
            }
            policy.setPartialRefundRate(v);
        }
        if (updates.get("violationSuspensionThreshold") != null) {
            int v = toInt(updates.get("violationSuspensionThreshold"), 3);
            if (v < 1 || v > 10) throw new IllegalArgumentException("Ngưỡng vi phạm tạm khóa phải từ 1 đến 10");
            policy.setViolationSuspensionThreshold(v);
        }
        if (updates.get("minDepositAmount") != null) {
            policy.setMinDepositAmount(toDecimal(updates.get("minDepositAmount")).max(BigDecimal.ZERO));
        }
        if (updates.get("maxDepositAmount") != null) {
            policy.setMaxDepositAmount(toDecimal(updates.get("maxDepositAmount")).max(policy.getMinDepositAmount()));
        }
        if (updates.get("highSocThresholdPercent") != null) {
            policy.setHighSocThresholdPercent(toDecimal(updates.get("highSocThresholdPercent")));
        }
        if (updates.get("highSocAdjustmentFactor") != null) {
            policy.setHighSocAdjustmentFactor(toDecimal(updates.get("highSocAdjustmentFactor")));
        }
        if (updates.get("maxActiveBookingsPerCustomer") != null) {
            policy.setMaxActiveBookingsPerCustomer(Math.max(1, toInt(updates.get("maxActiveBookingsPerCustomer"), 1)));
        }

        policy.setUpdatedByUserId(adminId);
        policy.setUpdatedAt(nowVn());
        ChargingPolicyConfig saved = policyRepository.save(policy);
        recordAudit("POLICY", saved.getPolicyId(), "UPDATE_POLICY", adminId, "ADMIN", "ADMIN_CONFIG",
                asString(updates.get("reason")), beforeJson, toJsonSafe(saved));
        return saved;
    }

    // ==================== 2. ELIGIBLE VEHICLES & ESTIMATION ====================

    @Override
    @Transactional
    public Map<String, Object> getEligibleVehiclesForCustomer(Integer userId) {
        expireStaleHolds();
        User customer = userService.getUserById(userId);
        List<Contract> contracts = contractRepository.findByUserUserId(userId);
        LocalDateTime now = nowVn();

        List<Map<String, Object>> eligibleVehicles = contracts.stream()
                .filter(c -> c.getStatus() == ContractStatus.ACTIVE && c.getVehicle() != null)
                .filter(c -> c.getEndTime() == null || c.getEndTime().isAfter(now.minusMinutes(15)))
                .map(c -> {
                    Vehicle v = c.getVehicle();
                    Model m = v.getModel();
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("contractId", c.getContractId());
                    item.put("contractStatus", c.getStatus().name());
                    item.put("contractStartTime", c.getStartTime());
                    item.put("contractEndTime", c.getEndTime());
                    item.put("vehicleId", v.getVehicleId());
                    item.put("plateNumber", v.getPlateNumber());
                    item.put("brand", m != null ? m.getBrand() : "EV");
                    item.put("modelName", m != null ? m.getModelName() : "Xe điện");
                    item.put("vehicleType", m != null ? m.getVehicleType() : "EV");
                    item.put("batteryLevel", v.getBatteryLevel());
                    item.put("batteryCapacityKwh", resolveBatteryCapacity(m));
                    item.put("supportedConnectorTypes", resolveSupportedConnectors(m));
                    item.put("maxAcPowerKw", resolveMaxAcPower(m));
                    item.put("maxDcPowerKw", resolveMaxDcPower(m));
                    item.put("stationId", v.getStation() != null ? v.getStation().getStationId() : null);
                    item.put("stationName", v.getStation() != null ? v.getStation().getName() : null);
                    return item;
                })
                .toList();

        List<Booking> activeRegistrations = findCustomerActiveBookings(userId, now);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("eligibleVehicles", eligibleVehicles);
        res.put("hasEligibleContract", !eligibleVehicles.isEmpty());
        res.put("activeRegistrationCount", activeRegistrations.size());
        res.put("activeRegistrationId", activeRegistrations.isEmpty() ? null : activeRegistrations.get(0).getBookingId());
        res.put("chargingViolationCount", customer.getChargingViolationCount() != null ? customer.getChargingViolationCount() : 0);
        res.put("chargingBookingRestricted", Boolean.TRUE.equals(customer.getChargingBookingRestricted()));
        res.put("chargingRestrictionStatus", customer.getChargingRestrictionStatus() != null ? customer.getChargingRestrictionStatus() : "NONE");
        res.put("chargingRestrictionReason", customer.getChargingRestrictionReason());
        res.put("policy", getActivePolicy());
        return res;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> estimateCharging(Integer userId, Integer contractId, Integer portId,
                                                BigDecimal currentBattery, BigDecimal targetBattery,
                                                Integer requestedDurationMinutes) {
        return estimateCharging(userId, contractId, portId, currentBattery, targetBattery, requestedDurationMinutes, false, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> estimateCharging(Integer userId, Integer contractId, Integer portId,
                                                BigDecimal currentBattery, BigDecimal targetBattery,
                                                Integer requestedDurationMinutes, Boolean externalVehicle,
                                                BigDecimal externalBatteryCapacityKwh) {
        ChargingPolicyConfig policy = getActivePolicy();
        ChargingPort port = chargingPortRepository.findById(portId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc #" + portId));

        if (Boolean.TRUE.equals(externalVehicle) && contractId == null) {
            return computeEstimation(null, port, currentBattery, targetBattery, requestedDurationMinutes, policy, externalBatteryCapacityKwh);
        }

        Contract contract = requireValidActiveContract(userId, contractId);
        Vehicle vehicle = contract.getVehicle();
        return computeEstimation(vehicle, port, currentBattery, targetBattery, requestedDurationMinutes, policy, null);
    }

    @Override
    @Transactional
    public List<Map<String, Object>> getStationPortsWithAvailability(Integer stationId, LocalDateTime startTime, LocalDateTime endTime) {
        expireStaleHolds();
        List<ChargingPort> ports = stationId != null
                ? chargingPortRepository.findByStationStationId(stationId)
                : chargingPortRepository.findAll();

        LocalDateTime now = nowVn();
        return ports.stream().map(port -> {
            List<Booking> activeSlots = bookingRepository
                    .findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(port.getPortId(), ACTIVE_SLOT_STATUSES)
                    .stream()
                    .filter(b -> b.getBookingStatus() != BookingStatus.PENDING_PAYMENT
                            || (b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isAfter(now)))
                    .toList();

            boolean operational = !UNAVAILABLE_PORT_STATUSES.contains(port.getStatus());
            boolean slotFree = operational;
            if (slotFree && startTime != null && endTime != null) {
                slotFree = activeSlots.stream()
                        .noneMatch(b -> b.getStartTime().isBefore(endTime) && b.getEndTime().isAfter(startTime));
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("port", port);
            row.put("operational", operational);
            row.put("slotAvailable", slotFree);
            row.put("activeSlotCount", activeSlots.size());
            row.put("bookedSlots", activeSlots.stream().map(b -> Map.of(
                    "bookingId", b.getBookingId(),
                    "registrationCode", b.getRegistrationCode() != null ? b.getRegistrationCode() : ("#" + b.getBookingId()),
                    "startTime", b.getStartTime(),
                    "endTime", b.getEndTime(),
                    "status", b.getBookingStatus().name()
            )).toList());
            return row;
        }).toList();
    }

    private Map<String, Object> computeEstimation(Vehicle vehicle, ChargingPort port,
                                                  BigDecimal currentBattery, BigDecimal targetBattery,
                                                  Integer requestedDurationMinutes, ChargingPolicyConfig policy,
                                                  BigDecimal externalBatteryCapacityKwh) {
        if (currentBattery == null || targetBattery == null) {
            throw new IllegalArgumentException("Vui lòng nhập phần trăm pin hiện tại và phần trăm pin mong muốn");
        }
        if (currentBattery.compareTo(BigDecimal.ZERO) < 0 || currentBattery.compareTo(new BigDecimal("100")) > 0
                || targetBattery.compareTo(BigDecimal.ZERO) < 0 || targetBattery.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Phần trăm pin phải nằm trong khoảng từ 0% đến 100%");
        }
        if (currentBattery.compareTo(policy.getMaxCurrentBatteryPercent()) >= 0) {
            throw new IllegalArgumentException(String.format(
                    "Mức pin hiện tại (%s%%) phải nhỏ hơn %s%% mới đủ điều kiện đăng ký trạm sạc để tránh chiếm chỗ không cần thiết.",
                    currentBattery.stripTrailingZeros().toPlainString(),
                    policy.getMaxCurrentBatteryPercent().stripTrailingZeros().toPlainString()
            ));
        }
        if (targetBattery.compareTo(currentBattery) <= 0) {
            throw new IllegalArgumentException("Mức pin mục tiêu phải lớn hơn mức pin hiện tại");
        }

        BigDecimal batteryCapacity;
        BigDecimal vehicleMaxPower;
        if (vehicle != null) {
            Model model = vehicle.getModel();
            List<String> supportedConnectors = resolveSupportedConnectors(model);
            String portConnector = port.getConnectorType() != null ? port.getConnectorType().name() : "";
            if (!supportedConnectors.contains(portConnector)) {
                throw new IllegalArgumentException(String.format(
                        "Xe %s (%s) chỉ hỗ trợ cổng %s, không tương thích với trụ %s (chuẩn %s).",
                        model != null ? model.getModelName() : vehicle.getPlateNumber(),
                        vehicle.getPlateNumber(),
                        String.join(", ", supportedConnectors),
                        port.getPortCode(),
                        port.getConnectorType() != null ? port.getConnectorType().getValue() : portConnector
                ));
            }
            batteryCapacity = resolveBatteryCapacity(model);
            vehicleMaxPower = port.getChargerType() == ChargerType.AC_STANDARD
                    ? resolveMaxAcPower(model)
                    : resolveMaxDcPower(model);
        } else {
            BigDecimal cap = externalBatteryCapacityKwh != null ? externalBatteryCapacityKwh : new BigDecimal("60");
            if (cap.compareTo(new BigDecimal("15")) < 0) cap = new BigDecimal("15");
            if (cap.compareTo(new BigDecimal("150")) > 0) cap = new BigDecimal("150");
            batteryCapacity = cap;
            vehicleMaxPower = port.getChargerType() == ChargerType.AC_STANDARD
                    ? new BigDecimal("11")
                    : (port.getMaxPowerKw() != null ? port.getMaxPowerKw() : new BigDecimal("60"));
        }
        if (vehicleMaxPower.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Xe không hỗ trợ loại sạc " + port.getChargerType().getValue() + " của trụ " + port.getPortCode());
        }

        // Effective power never exceeds what the vehicle can accept!
        BigDecimal effectivePowerKw = port.getMaxPowerKw().min(vehicleMaxPower);
        BigDecimal efficiency = policy.getChargingEfficiency() != null ? policy.getChargingEfficiency() : new BigDecimal("0.90");

        // E = Capacity * (Target - Current) / 100
        BigDecimal energyNeededKwh = batteryCapacity
                .multiply(targetBattery.subtract(currentBattery))
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);

        // T = E / (P_eff * efficiency) * 60
        BigDecimal baseMinutesDec = energyNeededKwh
                .divide(effectivePowerKw.multiply(efficiency), 4, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("60"));

        boolean highSocWarning = targetBattery.compareTo(policy.getHighSocThresholdPercent()) >= 0;
        BigDecimal adjustedMinutesDec = highSocWarning
                ? baseMinutesDec.multiply(policy.getHighSocAdjustmentFactor())
                : baseMinutesDec;

        int rawEstimatedMinutes = Math.max(1, adjustedMinutesDec.setScale(0, RoundingMode.CEILING).intValue());
        int step = policy.getDurationStepMinutes() != null && policy.getDurationStepMinutes() > 0 ? policy.getDurationStepMinutes() : 15;
        int recommendedMinutes = Math.max(step, ((rawEstimatedMinutes + step - 1) / step) * step);
        int buffer = policy.getMaxDurationBufferMinutes() != null ? policy.getMaxDurationBufferMinutes() : 15;
        int maxAllowedMinutes = recommendedMinutes + buffer;

        List<Integer> allowedOptions = new ArrayList<>();
        for (int m = recommendedMinutes; m <= maxAllowedMinutes; m += step) {
            allowedOptions.add(m);
        }

        int selectedMinutes = requestedDurationMinutes != null ? requestedDurationMinutes : recommendedMinutes;
        if (requestedDurationMinutes != null) {
            if (requestedDurationMinutes % step != 0) {
                throw new IllegalArgumentException("Thời lượng đăng ký phải làm tròn theo bước " + step + " phút");
            }
            if (requestedDurationMinutes < recommendedMinutes) {
                throw new IllegalArgumentException("Thời lượng đăng ký tối thiểu cho mức pin mục tiêu là " + recommendedMinutes + " phút");
            }
            if (requestedDurationMinutes > maxAllowedMinutes) {
                throw new IllegalArgumentException(String.format(
                        "Thời lượng đăng ký (%d phút) vượt quá giới hạn tối đa cho phép là %d phút (ước tính %d phút + tối đa %d phút).",
                        requestedDurationMinutes, maxAllowedMinutes, recommendedMinutes, buffer
                ));
            }
        }

        BigDecimal durationHours = BigDecimal.valueOf(selectedMinutes)
                .divide(new BigDecimal("60"), 6, RoundingMode.HALF_UP);
        BigDecimal slotFee = port.getHourlyRate().multiply(durationHours).setScale(0, RoundingMode.HALF_UP);
        BigDecimal estimatedEnergyFee = energyNeededKwh.multiply(port.getPricePerKwh()).setScale(0, RoundingMode.HALF_UP);
        BigDecimal depositAmount = port.getDepositAmount() != null ? port.getDepositAmount().setScale(0, RoundingMode.HALF_UP) : new BigDecimal("100000");
        BigDecimal prepaidTotal = slotFee.add(estimatedEnergyFee).add(depositAmount);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("compatible", true);
        result.put("externalVehicle", vehicle == null);
        result.put("vehicleId", vehicle != null ? vehicle.getVehicleId() : null);
        result.put("plateNumber", vehicle != null ? vehicle.getPlateNumber() : null);
        result.put("batteryCapacityKwh", batteryCapacity);
        result.put("vehicleMaxPowerKw", vehicleMaxPower);
        result.put("portMaxPowerKw", port.getMaxPowerKw());
        result.put("effectivePowerKw", effectivePowerKw);
        result.put("efficiency", efficiency);
        result.put("currentBatteryPercent", currentBattery);
        result.put("targetBatteryPercent", targetBattery);
        result.put("estimatedEnergyKwh", energyNeededKwh);
        result.put("energyIsEstimated", true);
        result.put("rawEstimatedMinutes", rawEstimatedMinutes);
        result.put("recommendedDurationMinutes", recommendedMinutes);
        result.put("maxAllowedDurationMinutes", maxAllowedMinutes);
        result.put("selectedDurationMinutes", selectedMinutes);
        result.put("allowedDurationOptions", allowedOptions);
        result.put("highSocWarning", highSocWarning);
        result.put("highSocMessage", highSocWarning
                ? "Mức pin mục tiêu từ " + policy.getHighSocThresholdPercent().stripTrailingZeros().toPlainString()
                  + "% trở lên: tốc độ sạc thực tế thường chậm lại gần 100%, hệ thống đã cộng hệ số điều chỉnh ước tính."
                : null);
        result.put("slotFee", slotFee);
        result.put("estimatedEnergyFee", estimatedEnergyFee);
        result.put("depositAmount", depositAmount);
        result.put("prepaidTotal", prepaidTotal);
        result.put("hourlyRate", port.getHourlyRate());
        result.put("pricePerKwh", port.getPricePerKwh());
        result.put("idleFeePerMinute", port.getIdleFeePerMinute());
        result.put("lateArrivalFeePerMinute", resolvePortLateFee(port, policy));
        result.put("overtimeGraceMinutes", resolvePortGraceMinutes(port, policy));
        return result;
    }

    // ==================== 3. CREATE REGISTRATION & 5-MIN SLOT HOLD ====================

    @Override
    @Transactional
    public Map<String, Object> createRegistration(Integer userId, Map<String, Object> payload) {
        LocalDateTime now = nowVn();
        expireStaleHoldsAt(now);

        ChargingPolicyConfig policy = getActivePolicy();
        User customer = userService.getUserById(userId);

        // 1. Check customer privilege (violation strike 3 locks ONLY charging booking, never login)
        if (Boolean.TRUE.equals(customer.getChargingBookingRestricted())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Quyền đăng ký trạm sạc của tài khoản đang bị tạm khóa: "
                            + (customer.getChargingRestrictionReason() != null
                               ? customer.getChargingRestrictionReason()
                               : "Vi phạm chính sách trạm sạc. Vui lòng liên hệ Admin xem xét."));
        }

        // 2. Check customer active booking limit (default max 1 active registration per customer)
        List<Booking> activeCustomerBookings = findCustomerActiveBookings(userId, now);
        if (activeCustomerBookings.size() >= policy.getMaxActiveBookingsPerCustomer()) {
            throw new IllegalStateException(
                    "Mỗi khách hàng chỉ được có tối đa " + policy.getMaxActiveBookingsPerCustomer()
                            + " đăng ký trạm sạc đang hoạt động (Mã hiện tại: "
                            + activeCustomerBookings.get(0).getRegistrationCode()
                            + "). Vui lòng hoàn tất hoặc hủy lượt trước."
            );
        }

        // 3. Validate active rental contract OR external personal EV
        Integer contractId = toIntObj(payload.get("contractId"));
        Integer portId = toIntObj(payload.get("portId"));
        if (portId == null) throw new IllegalArgumentException("Vui lòng chọn trụ sạc");

        boolean isExternalVehicle = payload.get("externalVehicle") != null
                && Boolean.parseBoolean(payload.get("externalVehicle").toString());
        BigDecimal externalBatteryCapacity = toDecimal(payload.get("externalBatteryCapacityKwh"));

        Contract contract = null;
        Vehicle vehicle = null;
        String resolvedPlate;
        if (isExternalVehicle && contractId == null) {
            String rawPlate = asString(payload.get("vehiclePlate"));
            if (rawPlate == null || rawPlate.trim().isEmpty()) {
                throw new IllegalArgumentException("Vui lòng nhập biển số xe điện cá nhân để đăng ký trạm sạc");
            }
            resolvedPlate = rawPlate.trim().toUpperCase();
        } else {
            contract = requireValidActiveContract(userId, contractId);
            vehicle = contract.getVehicle();
            resolvedPlate = vehicle.getPlateNumber();
        }

        BigDecimal currentBattery = toDecimal(payload.get("currentBatteryPercent"));
        BigDecimal targetBattery = toDecimal(payload.get("targetBatteryPercent"));
        Integer requestedDuration = toIntObj(payload.get("durationMinutes"));
        LocalDateTime startTime = parseDateTime(asString(payload.get("startTime")));
        if (startTime == null) {
            throw new IllegalArgumentException("Vui lòng chọn thời gian bắt đầu sạc");
        }
        if (startTime.isBefore(now.minusMinutes(5))) {
            throw new IllegalArgumentException("Thời gian bắt đầu sạc không được nằm trong quá khứ");
        }
        if (contract != null && contract.getEndTime() != null && startTime.isAfter(contract.getEndTime())) {
            throw new IllegalArgumentException("Thời gian sạc vượt quá thời hạn hợp đồng thuê xe #" + contract.getContractId());
        }

        // 4. Acquire PESSIMISTIC_WRITE lock on ChargingPort to guarantee concurrency safety
        ChargingPort port = chargingPortRepository.findByIdForUpdate(portId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc #" + portId));

        if (UNAVAILABLE_PORT_STATUSES.contains(port.getStatus())) {
            throw new IllegalStateException("Trụ sạc " + port.getPortCode() + " hiện đang " + port.getStatus().getValue() + ", không thể đăng ký");
        }

        // 5. Run full battery, compatibility & duration validation
        Map<String, Object> est = computeEstimation(vehicle, port, currentBattery, targetBattery, requestedDuration, policy, externalBatteryCapacity);
        int finalDuration = (Integer) est.get("selectedDurationMinutes");
        LocalDateTime endTime = startTime.plusMinutes(finalDuration);

        if (contract != null && contract.getEndTime() != null && endTime.isAfter(contract.getEndTime())) {
            throw new IllegalArgumentException("Khung giờ sạc kết thúc (" + endTime.format(SLOT_FMT)
                    + ") vượt quá thời điểm trả xe của hợp đồng (" + contract.getEndTime().format(SLOT_FMT) + ")");
        }

        validateOperatingHours(port.getStation(), startTime, endTime);

        // 6. Check overlapping port bookings (including active 5-min holds!)
        List<Booking> portOverlaps = bookingRepository
                .findOverlappingPortBookings(portId, startTime, endTime, ACTIVE_SLOT_STATUSES)
                .stream()
                .filter(b -> b.getBookingStatus() != BookingStatus.PENDING_PAYMENT
                        || (b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isAfter(now)))
                .toList();
        if (!portOverlaps.isEmpty()) {
            Booking first = portOverlaps.get(0);
            throw new IllegalStateException(String.format(
                    "Trụ sạc %s đã có người giữ chỗ/đăng ký trong khung giờ %s - %s. Vui lòng chọn khung giờ hoặc trụ khác.",
                    port.getPortCode(),
                    first.getStartTime().format(SLOT_FMT),
                    first.getEndTime().format(SLOT_FMT)
            ));
        }

        // 7. Prevent same vehicle from having overlapping bookings (even across accounts)
        if (vehicle != null) {
            List<Booking> vehicleOverlaps = bookingRepository
                    .findOverlappingVehicleBookings(vehicle.getVehicleId(), startTime, endTime, ACTIVE_SLOT_STATUSES)
                    .stream()
                    .filter(b -> b.getBookingStatus() != BookingStatus.PENDING_PAYMENT
                            || (b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isAfter(now)))
                    .toList();
            if (!vehicleOverlaps.isEmpty()) {
                throw new IllegalStateException("Xe " + vehicle.getPlateNumber() + " đã có lịch đăng ký sạc trùng khung giờ này.");
            }
        }

        // 8. Build Registration with full Pricing & Policy Snapshot
        String regCode = "CHG-" + now.format(CODE_DATE_FMT) + "-" + String.format("%04d", new Random().nextInt(9000) + 1000);
        String qrToken = "EVR-QR-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();

        Booking booking = new Booking();
        booking.setRegistrationCode(regCode);
        booking.setQrCodeToken(qrToken);
        booking.setQrUsed(Boolean.FALSE);
        booking.setUser(customer);
        booking.setStation(port.getStation());
        booking.setPort(port);
        booking.setVehicle(vehicle);
        booking.setContract(contract);
        booking.setVehiclePlate(resolvedPlate);
        booking.setStartTime(startTime);
        booking.setEndTime(endTime);
        booking.setHoldExpiresAt(now.plusMinutes(policy.getSlotHoldMinutes()));

        // Battery & estimation snapshot
        booking.setCurrentBatteryPercent(currentBattery);
        booking.setTargetBatteryPercent(targetBattery);
        booking.setEstimatedEnergyKwh((BigDecimal) est.get("estimatedEnergyKwh"));
        booking.setEnergyIsEstimated(Boolean.TRUE);
        booking.setEffectivePowerKw((BigDecimal) est.get("effectivePowerKw"));
        booking.setEstimatedChargingMinutes((Integer) est.get("recommendedDurationMinutes"));
        booking.setBookedDurationMinutes(finalDuration);
        booking.setHighSocWarning((Boolean) est.get("highSocWarning"));

        // Pricing & policy snapshot (immutable after booking!)
        BigDecimal lateFeePerMin = resolvePortLateFee(port, policy);
        int overtimeGrace = resolvePortGraceMinutes(port, policy);
        booking.setSnapshotHourlyRate(port.getHourlyRate());
        booking.setSnapshotPricePerKwh(port.getPricePerKwh());
        booking.setSnapshotIdleFeePerMinute(port.getIdleFeePerMinute());
        booking.setSnapshotDepositAmount((BigDecimal) est.get("depositAmount"));
        booking.setSnapshotLateFeePerMinute(lateFeePerMin);
        booking.setSnapshotOvertimeGraceMinutes(overtimeGrace);
        booking.setSnapshotEfficiency(policy.getChargingEfficiency());

        // Independent fee breakdown
        BigDecimal slotFee = (BigDecimal) est.get("slotFee");
        BigDecimal estEnergyFee = (BigDecimal) est.get("estimatedEnergyFee");
        BigDecimal depositAmt = (BigDecimal) est.get("depositAmount");
        BigDecimal prepaidTotal = (BigDecimal) est.get("prepaidTotal");

        booking.setSlotFee(slotFee);
        booking.setEstimatedEnergyFee(estEnergyFee);
        booking.setActualEnergyFee(BigDecimal.ZERO);
        booking.setDepositAmount(depositAmt);
        booking.setLateArrivalDeduction(BigDecimal.ZERO);
        booking.setIdleFee(BigDecimal.ZERO);
        booking.setDepositForfeitedAmount(BigDecimal.ZERO);
        booking.setPrepaidTotal(prepaidTotal);
        booking.setEstimatedPrice(slotFee.add(estEnergyFee));
        booking.setRefundAmount(BigDecimal.ZERO);
        booking.setAdditionalDueAmount(BigDecimal.ZERO);

        // 3 Independent Status Groups
        booking.setBookingStatus(BookingStatus.PENDING_PAYMENT);
        booking.setSessionStatus(ChargingSessionStatus.NOT_STARTED);
        booking.setPaymentStatus(ChargingPaymentStatus.PENDING);

        booking.setNotes(asString(payload.get("notes")));
        booking.setDataSource("DEMO_CUSTOMER_REGISTRATION");
        booking.setCreatedAt(now);
        booking.setUpdatedAt(now);

        Booking saved = bookingRepository.save(booking);
        recordAudit("BOOKING", saved.getBookingId(), "CREATE_SLOT_HOLD", userId, "CUSTOMER",
                "DEMO_CUSTOMER_REGISTRATION", "Giữ slot tạm " + policy.getSlotHoldMinutes() + " phút chờ thanh toán",
                null, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("booking", saved);
        response.put("estimation", est);
        response.put("holdMinutes", policy.getSlotHoldMinutes());
        response.put("holdExpiresAt", saved.getHoldExpiresAt());
        return response;
    }

    // ==================== 4. DEMO PAYMENT & ATOMIC CONFIRMATION ====================

    @Override
    @Transactional
    public Map<String, Object> processDemoPayment(Integer bookingId, Integer userId, Map<String, Object> payload) {
        LocalDateTime now = parseOptionalDateTime(payload != null ? payload.get("simulatedNow") : null, nowVn());
        Booking booking = getBookingOrThrow(bookingId);
        assertOwnerOrAdmin(booking, userId);

        if (booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Đăng ký #" + bookingId + " không ở trạng thái chờ thanh toán (hiện tại: " + booking.getBookingStatus() + ")");
        }

        // Check 5-minute slot hold expiry
        if (booking.getHoldExpiresAt() != null && now.isAfter(booking.getHoldExpiresAt())) {
            String before = toJsonSafe(summarizeBooking(booking));
            booking.setBookingStatus(BookingStatus.EXPIRED);
            booking.setPaymentStatus(ChargingPaymentStatus.FAILED);
            booking.setCancelReason("Hết thời gian giữ slot tạm 5 phút chưa hoàn tất thanh toán");
            booking.setUpdatedAt(now);
            bookingRepository.save(booking);
            recordAudit("BOOKING", bookingId, "HOLD_EXPIRED", userId, "SYSTEM", "DEMO_PAYMENT",
                    "Quá thời hạn giữ slot tạm 5 phút", before, toJsonSafe(summarizeBooking(booking)));
            Map<String, Object> expiredResp = new LinkedHashMap<>();
            expiredResp.put("paid", false);
            expiredResp.put("expired", true);
            expiredResp.put("message", "Hết thời hạn 5 phút giữ slot tạm. Slot đã được tự động giải phóng, vui lòng đặt lại.");
            expiredResp.put("booking", booking);
            return expiredResp;
        }

        String methodStr = payload != null ? asString(payload.get("paymentMethod")) : "E_WALLET";
        PaymentMethod method = parsePaymentMethod(methodStr);
        String simulateResult = payload != null && payload.get("simulateResult") != null
                ? payload.get("simulateResult").toString().trim().toUpperCase()
                : "SUCCESS";
        boolean simulateUpdateFailure = payload != null && Boolean.TRUE.equals(payload.get("simulateUpdateFailure"));

        String before = toJsonSafe(summarizeBooking(booking));

        // Scenario #23: Simulated payment failure
        if ("FAILED".equals(simulateResult)) {
            Payment failedPay = new Payment();
            failedPay.setBooking(booking);
            failedPay.setPaymentType(PaymentType.CHARGING_PREPAYMENT);
            failedPay.setMethod(method);
            failedPay.setAmount(booking.getPrepaidTotal());
            failedPay.setPaymentDate(now);
            failedPay.setStatus(PaymentStatus.FAILED);
            failedPay.setTransactionRef("DEMO-FAIL-" + bookingId + "-" + (System.currentTimeMillis() % 100000));
            failedPay.setNotes("Giao dịch thanh toán mô phỏng thất bại (DEMO — không phải tiền thật)");
            failedPay.setIsDemoTransaction(Boolean.TRUE);
            failedPay.setCreatedByUserId(userId);
            failedPay.setUpdatedAt(now);
            paymentRepository.save(failedPay);

            booking.setPaymentStatus(ChargingPaymentStatus.FAILED);
            booking.setUpdatedAt(now);
            bookingRepository.save(booking);

            recordAudit("PAYMENT", failedPay.getPaymentId(), "DEMO_PAYMENT_FAILED", userId, "CUSTOMER",
                    "DEMO_PAYMENT", "Mô phỏng thanh toán thất bại", before, toJsonSafe(summarizeBooking(booking)));

            Map<String, Object> failResp = new LinkedHashMap<>();
            failResp.put("paid", false);
            failResp.put("expired", false);
            failResp.put("message", "Giao dịch thanh toán mô phỏng thất bại. Slot vẫn được giữ tạm trong thời hạn còn lại để bạn thử lại.");
            failResp.put("booking", booking);
            failResp.put("payment", failedPay);
            return failResp;
        }

        // Re-lock port & re-verify no conflict before confirming
        ChargingPort port = chargingPortRepository.findByIdForUpdate(booking.getPort().getPortId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc"));
        if (UNAVAILABLE_PORT_STATUSES.contains(port.getStatus())) {
            throw new IllegalStateException("Trụ sạc " + port.getPortCode() + " vừa chuyển sang trạng thái tạm ngừng, không thể xác nhận thanh toán");
        }

        // Create independent Payment records (Prepayment for slot + est energy, AND separate Deposit record)
        BigDecimal servicePrepay = nvl(booking.getSlotFee()).add(nvl(booking.getEstimatedEnergyFee()));
        String baseRef = "DEMO-CHG-" + bookingId + "-" + (System.currentTimeMillis() % 100000);

        Payment prepayRecord = new Payment();
        prepayRecord.setBooking(booking);
        prepayRecord.setPaymentType(PaymentType.CHARGING_PREPAYMENT);
        prepayRecord.setMethod(method);
        prepayRecord.setAmount(servicePrepay);
        prepayRecord.setPaymentDate(now);
        prepayRecord.setStatus(PaymentStatus.SUCCESS);
        prepayRecord.setTransactionRef(baseRef + "-SVC");
        prepayRecord.setNotes("Thanh toán trước mô phỏng (Phí giữ trụ " + booking.getSlotFee() + "đ + Phí điện dự kiến " + booking.getEstimatedEnergyFee() + "đ)");
        prepayRecord.setIsDemoTransaction(Boolean.TRUE);
        prepayRecord.setCreatedByUserId(userId);
        prepayRecord.setUpdatedAt(now);
        paymentRepository.save(prepayRecord);

        Payment depositRecord = new Payment();
        depositRecord.setBooking(booking);
        depositRecord.setPaymentType(PaymentType.CHARGING_DEPOSIT);
        depositRecord.setMethod(method);
        depositRecord.setAmount(nvl(booking.getDepositAmount()));
        depositRecord.setPaymentDate(now);
        depositRecord.setStatus(PaymentStatus.HELD);
        depositRecord.setTransactionRef(baseRef + "-DEP");
        depositRecord.setNotes("Tiền cọc bảo đảm đăng ký trạm sạc mô phỏng (tách riêng khỏi phí giữ trụ & phí điện)");
        depositRecord.setIsDemoTransaction(Boolean.TRUE);
        depositRecord.setCreatedByUserId(userId);
        depositRecord.setUpdatedAt(now);
        paymentRepository.save(depositRecord);

        // Scenario #24: Payment created but updating registration fails -> full @Transactional rollback!
        if (simulateUpdateFailure) {
            throw new IllegalStateException("Mô phỏng lỗi cập nhật đăng ký sau khi thanh toán — toàn bộ giao dịch đã được hoàn tác (rollback) an toàn!");
        }

        booking.setBookingStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(ChargingPaymentStatus.PAID);
        booking.setHoldExpiresAt(null);
        booking.setUpdatedAt(now);
        Booking saved = bookingRepository.save(booking);

        // If booking starts within 60 minutes and port is AVAILABLE, reflect RESERVED status
        if (port.getStatus() == ChargingPortStatus.AVAILABLE
                && !saved.getStartTime().isAfter(now.plusMinutes(60))) {
            ChargingPortStatus oldPortStatus = port.getStatus();
            port.setStatus(ChargingPortStatus.RESERVED);
            port.setUpdatedAt(now);
            chargingPortRepository.save(port);
            chargingPortService.syncStationSlotCounts(port.getStation().getStationId());
            recordAudit("PORT", port.getPortId(), "PORT_RESERVED", userId, "SYSTEM", "BOOKING_CONFIRM",
                    "Trụ chuyển sang Đã được đăng ký cho mã " + saved.getRegistrationCode(),
                    oldPortStatus.name(), ChargingPortStatus.RESERVED.name());
        }

        recordAudit("BOOKING", saved.getBookingId(), "PAYMENT_CONFIRMED", userId, "CUSTOMER",
                "DEMO_PAYMENT", "Thanh toán mô phỏng thành công (" + baseRef + ")",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paid", true);
        result.put("expired", false);
        result.put("isDemoTransaction", true);
        result.put("booking", saved);
        result.put("payments", List.of(prepayRecord, depositRecord));
        result.put("cancellationPolicy", buildCancellationPolicyText(getActivePolicy()));
        return result;
    }

    @Override
    @Transactional
    public int expireStaleHolds() {
        return expireStaleHoldsAt(nowVn());
    }

    @Override
    @Transactional
    public int expireStaleHoldsAt(LocalDateTime referenceNow) {
        LocalDateTime now = referenceNow != null ? referenceNow : nowVn();
        List<Booking> expired = bookingRepository.findByBookingStatusAndHoldExpiresAtBefore(BookingStatus.PENDING_PAYMENT, now);
        for (Booking b : expired) {
            String before = toJsonSafe(summarizeBooking(b));
            b.setBookingStatus(BookingStatus.EXPIRED);
            b.setPaymentStatus(ChargingPaymentStatus.FAILED);
            b.setCancelReason("Hết thời hạn giữ slot tạm 5 phút chưa hoàn tất thanh toán");
            b.setUpdatedAt(now);
            bookingRepository.save(b);
            recordAudit("BOOKING", b.getBookingId(), "AUTO_EXPIRE_HOLD", null, "SYSTEM", "SLOT_HOLD_TIMER",
                    "Tự động giải phóng slot quá 5 phút giữ chỗ", before, toJsonSafe(summarizeBooking(b)));
        }
        return expired.size();
    }

    // ==================== 5. CHECK-IN, START, EXTEND, END SESSION ====================

    @Override
    @Transactional
    public Map<String, Object> checkIn(Integer userId, Map<String, Object> payload) {
        LocalDateTime now = parseOptionalDateTime(payload != null ? payload.get("simulatedNow") : null, nowVn());
        ChargingPolicyConfig policy = getActivePolicy();

        String qrToken = payload != null ? asString(payload.get("qrCodeToken")) : null;
        String regCode = payload != null ? asString(payload.get("registrationCode")) : null;
        Integer bookingId = payload != null ? toIntObj(payload.get("bookingId")) : null;

        Booking booking;
        if (qrToken != null && !qrToken.isBlank()) {
            booking = bookingRepository.findByQrCodeToken(qrToken.trim())
                    .orElseThrow(() -> new IllegalArgumentException("Mã QR check-in không hợp lệ"));
        } else if (regCode != null && !regCode.isBlank()) {
            booking = bookingRepository.findByRegistrationCodeIgnoreCase(regCode.trim())
                    .orElseThrow(() -> new IllegalArgumentException("Mã đăng ký " + regCode + " không tồn tại"));
        } else if (bookingId != null) {
            booking = getBookingOrThrow(bookingId);
        } else {
            throw new IllegalArgumentException("Vui lòng nhập mã QR hoặc mã đăng ký để check-in");
        }

        // Verify ownership, contract, vehicle, station
        if (!booking.getUser().getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Mã đăng ký này không thuộc tài khoản của bạn");
        }
        if (Boolean.TRUE.equals(booking.getQrUsed())) {
            throw new IllegalStateException("Mã QR/đăng ký này đã được sử dụng check-in trước đó, không thể dùng lại nhiều lần");
        }
        if (booking.getBookingStatus() != BookingStatus.CONFIRMED) {
            throw new IllegalStateException("Chỉ có thể check-in đăng ký ở trạng thái Đã xác nhận (CONFIRMED). Hiện tại: " + booking.getBookingStatus());
        }
        if (booking.getContract() != null && booking.getContract().getStatus() != ContractStatus.ACTIVE) {
            throw new IllegalStateException("Hợp đồng thuê xe #" + booking.getContract().getContractId() + " không còn hiệu lực, không thể sử dụng lịch sạc");
        }
        if (booking.getPort() != null && UNAVAILABLE_PORT_STATUSES.contains(booking.getPort().getStatus())) {
            throw new IllegalStateException("Trụ sạc " + booking.getPort().getPortCode() + " hiện đang tạm ngừng/bảo trì");
        }
        if (now.isBefore(booking.getStartTime().minusMinutes(30))) {
            throw new IllegalArgumentException("Chỉ được check-in trước giờ đăng ký tối đa 30 phút (từ "
                    + booking.getStartTime().minusMinutes(30).format(SLOT_FMT) + ")");
        }

        long rawLateMinutes = Math.max(0L, Duration.between(booking.getStartTime(), now).toMinutes());
        if (rawLateMinutes > policy.getNoShowGraceMinutes()) {
            throw new IllegalStateException("Bạn đã trễ quá thời gian chờ cho phép ("
                    + policy.getNoShowGraceMinutes() + " phút). Lịch đăng ký đã quá hạn check-in và sẽ bị xử lý No-show.");
        }

        String before = toJsonSafe(summarizeBooking(booking));
        int lateGrace = policy.getLateArrivalGraceMinutes() != null ? policy.getLateArrivalGraceMinutes() : 5;
        long penalizedLateMinutes = rawLateMinutes > lateGrace ? (rawLateMinutes - lateGrace) : 0L;

        BigDecimal lateFeeRate = booking.getSnapshotLateFeePerMinute() != null
                ? booking.getSnapshotLateFeePerMinute()
                : policy.getDefaultLateArrivalFeePerMinute();
        BigDecimal depositAmt = nvl(booking.getDepositAmount());
        BigDecimal rawDeduction = BigDecimal.valueOf(penalizedLateMinutes)
                .multiply(lateFeeRate)
                .setScale(0, RoundingMode.HALF_UP);
        // Deduction must NEVER exceed deposit amount (Section VIII.4)
        BigDecimal lateDeduction = rawDeduction.min(depositAmt);

        booking.setCheckedInAt(now);
        booking.setQrUsed(Boolean.TRUE);
        booking.setLateMinutes((int) rawLateMinutes);
        booking.setLateArrivalDeduction(lateDeduction);
        booking.setBookingStatus(BookingStatus.CHECKED_IN);
        booking.setUpdatedAt(now);

        if (lateDeduction.compareTo(BigDecimal.ZERO) > 0) {
            booking.setDepositForfeitedAmount(nvl(booking.getDepositForfeitedAmount()).add(lateDeduction).min(depositAmt));
            booking.setPaymentStatus(lateDeduction.compareTo(depositAmt) >= 0
                    ? ChargingPaymentStatus.FULLY_DEDUCTED
                    : ChargingPaymentStatus.PARTIALLY_DEDUCTED);

            Payment deductionPay = new Payment();
            deductionPay.setBooking(booking);
            deductionPay.setPaymentType(PaymentType.CHARGING_DEDUCTION);
            deductionPay.setMethod(PaymentMethod.E_WALLET);
            deductionPay.setAmount(lateDeduction);
            deductionPay.setPaymentDate(now);
            deductionPay.setStatus(lateDeduction.compareTo(depositAmt) >= 0
                    ? PaymentStatus.FULLY_DEDUCTED
                    : PaymentStatus.PARTIALLY_DEDUCTED);
            deductionPay.setTransactionRef("DEMO-LATE-" + booking.getBookingId() + "-" + (System.currentTimeMillis() % 10000));
            deductionPay.setNotes("Khấu trừ tiền cọc do đến muộn " + rawLateMinutes + " phút (tính phạt "
                    + penalizedLateMinutes + " phút × " + lateFeeRate + "đ/phút)");
            deductionPay.setIsDemoTransaction(Boolean.TRUE);
            deductionPay.setCreatedByUserId(userId);
            deductionPay.setUpdatedAt(now);
            paymentRepository.save(deductionPay);
        }

        Booking saved = bookingRepository.save(booking);
        recordAudit("BOOKING", saved.getBookingId(), "CUSTOMER_CHECK_IN", userId, "CUSTOMER",
                "QR_CHECKIN", rawLateMinutes > 0
                        ? "Check-in muộn " + rawLateMinutes + " phút, khấu trừ cọc " + lateDeduction + "đ"
                        : "Check-in đúng giờ",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("onTime", penalizedLateMinutes == 0);
        resp.put("lateMinutes", rawLateMinutes);
        resp.put("penalizedLateMinutes", penalizedLateMinutes);
        resp.put("lateArrivalDeduction", lateDeduction);
        resp.put("remainingDeposit", depositAmt.subtract(lateDeduction).max(BigDecimal.ZERO));
        return resp;
    }

    @Override
    @Transactional
    public Map<String, Object> startSession(Integer bookingId, Integer userId, Map<String, Object> payload) {
        LocalDateTime now = parseOptionalDateTime(payload != null ? payload.get("simulatedNow") : null, nowVn());
        Booking booking = getBookingOrThrow(bookingId);
        assertOwnerOrAdmin(booking, userId);

        if (booking.getBookingStatus() != BookingStatus.CHECKED_IN) {
            throw new IllegalStateException("Bạn cần Check-in hợp lệ trước khi bắt đầu phiên sạc (trạng thái hiện tại: " + booking.getBookingStatus() + ")");
        }
        if (booking.getSessionStatus() != ChargingSessionStatus.NOT_STARTED) {
            throw new IllegalStateException("Phiên sạc này đã được bắt đầu hoặc kết thúc rồi");
        }

        ChargingPort port = chargingPortRepository.findByIdForUpdate(booking.getPort().getPortId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc"));
        if (UNAVAILABLE_PORT_STATUSES.contains(port.getStatus())) {
            throw new IllegalStateException("Trụ sạc " + port.getPortCode() + " hiện đang tạm ngừng/bảo trì");
        }
        if (port.getStatus() == ChargingPortStatus.OCCUPIED) {
            throw new IllegalStateException("Trụ sạc " + port.getPortCode() + " hiện đang có phiên sạc khác hoạt động");
        }

        // Check customer has no other active charging session
        List<Booking> customerCharging = bookingRepository.findByUserUserIdAndBookingStatusIn(
                booking.getUser().getUserId(), List.of(BookingStatus.IN_PROGRESS, BookingStatus.CHARGING));
        if (!customerCharging.isEmpty()) {
            throw new IllegalStateException("Bạn đang có một phiên sạc khác đang diễn ra, không thể mở phiên mới cùng lúc");
        }

        BigDecimal startBattery = payload != null && payload.get("startBattery") != null
                ? toDecimal(payload.get("startBattery"))
                : booking.getCurrentBatteryPercent();
        if (startBattery == null || startBattery.compareTo(BigDecimal.ZERO) < 0 || startBattery.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Mức pin trước khi sạc phải từ 0% đến 100%");
        }

        String before = toJsonSafe(summarizeBooking(booking));
        ChargingPortStatus oldPortStatus = port.getStatus();

        booking.setStartBattery(startBattery);
        if (payload != null) {
            booking.setPreChargeEvidenceImages(toJsonListSafe(payload.get("evidenceImages")));
            booking.setPreChargeEvidenceVideos(toJsonListSafe(payload.get("evidenceVideos")));
            booking.setPreChargeNotes(asString(payload.get("notes")));
        }
        booking.setActualStartTime(now);
        booking.setBookingStatus(BookingStatus.IN_PROGRESS);
        booking.setSessionStatus(ChargingSessionStatus.CHARGING);
        booking.setUpdatedAt(now);

        port.setStatus(ChargingPortStatus.OCCUPIED);
        port.setUpdatedAt(now);
        chargingPortRepository.save(port);
        chargingPortService.syncStationSlotCounts(port.getStation().getStationId());

        Booking saved = bookingRepository.save(booking);
        recordAudit("SESSION", saved.getBookingId(), "SESSION_STARTED", userId, "CUSTOMER",
                "DEMO_CUSTOMER_SESSION", "Bắt đầu phiên sạc với pin ban đầu " + startBattery + "%",
                before, toJsonSafe(summarizeBooking(saved)));
        recordAudit("PORT", port.getPortId(), "PORT_OCCUPIED", userId, "SYSTEM",
                "SESSION_STARTED", "Trụ chuyển sang Đang sử dụng", oldPortStatus.name(), ChargingPortStatus.OCCUPIED.name());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("portStatus", port.getStatus().name());
        return resp;
    }

    @Override
    @Transactional
    public Map<String, Object> extendSession(Integer bookingId, Integer userId, Integer additionalMinutes) {
        LocalDateTime now = nowVn();
        expireStaleHoldsAt(now);

        Booking booking = getBookingOrThrow(bookingId);
        assertOwnerOrAdmin(booking, userId);

        if (booking.getSessionStatus() != ChargingSessionStatus.CHARGING
                && booking.getBookingStatus() != BookingStatus.IN_PROGRESS
                && booking.getBookingStatus() != BookingStatus.CHARGING) {
            throw new IllegalStateException("Chỉ có thể gia hạn phiên sạc đang hoạt động");
        }
        ChargingPolicyConfig policy = getActivePolicy();
        int step = policy.getDurationStepMinutes() != null ? policy.getDurationStepMinutes() : 15;
        if (additionalMinutes == null || additionalMinutes <= 0 || additionalMinutes % step != 0 || additionalMinutes > 120) {
            throw new IllegalArgumentException("Thời gian gia hạn phải là bội số dương của " + step + " phút (tối đa 120 phút/lần)");
        }

        ChargingPort port = chargingPortRepository.findByIdForUpdate(booking.getPort().getPortId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc"));

        LocalDateTime currentEnd = booking.getEndTime();
        LocalDateTime requestedNewEnd = currentEnd.plusMinutes(additionalMinutes);

        // Check operating hours
        validateOperatingHours(port.getStation(), booking.getStartTime(), requestedNewEnd);

        // Check if contract ends earlier
        if (booking.getContract() != null && booking.getContract().getEndTime() != null
                && requestedNewEnd.isAfter(booking.getContract().getEndTime())) {
            throw new IllegalStateException("Không thể gia hạn quá thời hạn trả xe của hợp đồng thuê #" + booking.getContract().getContractId());
        }

        // Check if next slot is ALREADY booked by another customer (Scenarios #17 & #18)
        List<Booking> conflicts = bookingRepository
                .findOverlappingPortBookingsExcluding(port.getPortId(), bookingId, currentEnd, requestedNewEnd, ACTIVE_SLOT_STATUSES)
                .stream()
                .filter(b -> b.getBookingStatus() != BookingStatus.PENDING_PAYMENT
                        || (b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isAfter(now)))
                .toList();

        if (!conflicts.isEmpty()) {
            Booking nextBooking = conflicts.get(0);
            throw new IllegalStateException(String.format(
                    "Slot tiếp theo đã có khách hàng khác đăng ký lúc %s (%s). Bạn bắt buộc phải kết thúc phiên sạc trước thời điểm này và không được gia hạn.",
                    nextBooking.getStartTime().format(SLOT_FMT),
                    nextBooking.getRegistrationCode() != null ? nextBooking.getRegistrationCode() : ("#" + nextBooking.getBookingId())
            ));
        }

        String before = toJsonSafe(summarizeBooking(booking));
        BigDecimal hourlyRate = booking.getSnapshotHourlyRate() != null ? booking.getSnapshotHourlyRate() : port.getHourlyRate();
        BigDecimal extraSlotFee = hourlyRate
                .multiply(BigDecimal.valueOf(additionalMinutes))
                .divide(new BigDecimal("60"), 0, RoundingMode.HALF_UP);

        booking.setEndTime(requestedNewEnd);
        booking.setBookedDurationMinutes((booking.getBookedDurationMinutes() != null ? booking.getBookedDurationMinutes() : 0) + additionalMinutes);
        booking.setExtendedMinutes((booking.getExtendedMinutes() != null ? booking.getExtendedMinutes() : 0) + additionalMinutes);
        booking.setSlotFee(nvl(booking.getSlotFee()).add(extraSlotFee));
        booking.setEstimatedPrice(nvl(booking.getSlotFee()).add(nvl(booking.getEstimatedEnergyFee())));
        booking.setUpdatedAt(now);

        Booking saved = bookingRepository.save(booking);
        recordAudit("SESSION", bookingId, "SESSION_EXTENDED", userId, "CUSTOMER",
                "DEMO_CUSTOMER_SESSION", "Gia hạn thêm " + additionalMinutes + " phút (slot tiếp theo trống), phụ phí giữ trụ +" + extraSlotFee + "đ",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("extended", true);
        resp.put("additionalMinutes", additionalMinutes);
        resp.put("extraSlotFee", extraSlotFee);
        resp.put("newEndTime", requestedNewEnd);
        resp.put("booking", saved);
        return resp;
    }

    @Override
    @Transactional
    public Map<String, Object> endSession(Integer bookingId, Integer userId, Map<String, Object> payload) {
        LocalDateTime now = parseOptionalDateTime(payload != null ? payload.get("simulatedNow") : null, nowVn());
        Booking booking = getBookingOrThrow(bookingId);
        assertOwnerOrAdmin(booking, userId);

        if (booking.getSessionStatus() != ChargingSessionStatus.CHARGING
                && booking.getBookingStatus() != BookingStatus.IN_PROGRESS
                && booking.getBookingStatus() != BookingStatus.CHARGING) {
            throw new IllegalStateException("Chỉ có thể kết thúc phiên sạc đang ở trạng thái Đang sạc");
        }

        BigDecimal endBattery = payload != null && payload.get("endBattery") != null
                ? toDecimal(payload.get("endBattery"))
                : null;
        if (endBattery == null) {
            throw new IllegalArgumentException("Vui lòng nhập phần trăm pin sau khi sạc");
        }
        if (endBattery.compareTo(BigDecimal.ZERO) < 0 || endBattery.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Phần trăm pin sau sạc phải nằm trong khoảng 0% - 100%");
        }

        BigDecimal startBattery = booking.getStartBattery() != null ? booking.getStartBattery() : booking.getCurrentBatteryPercent();
        boolean confirmAbnormal = payload != null && Boolean.TRUE.equals(payload.get("confirmAbnormal"));
        String abnormalReason = payload != null ? asString(payload.get("abnormalReason")) : null;

        // Scenario #15: End battery lower than start battery
        boolean isAbnormal = startBattery != null && endBattery.compareTo(startBattery) < 0;
        if (isAbnormal && !confirmAbnormal) {
            throw new IllegalArgumentException(String.format(
                    "Cảnh báo: Mức pin sau sạc (%s%%) thấp hơn mức pin trước sạc (%s%%)! Vui lòng kiểm tra lại, hoặc xác nhận dữ liệu bất thường kèm lý do để chuyển phiên sang Chờ xác minh.",
                    endBattery.stripTrailingZeros().toPlainString(),
                    startBattery.stripTrailingZeros().toPlainString()
            ));
        }
        if (isAbnormal && (abnormalReason == null || abnormalReason.isBlank())) {
            throw new IllegalArgumentException("Vui lòng nhập lý do xác nhận khi mức pin sau sạc thấp hơn mức pin trước sạc");
        }

        String before = toJsonSafe(summarizeBooking(booking));
        ChargingPort port = chargingPortRepository.findByIdForUpdate(booking.getPort().getPortId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc"));

        LocalDateTime actualStart = booking.getActualStartTime() != null ? booking.getActualStartTime() : booking.getStartTime();
        int actualDurationMinutes = (int) Math.max(1L, Duration.between(actualStart, now).toMinutes());

        booking.setActualEndTime(now);
        booking.setActualDurationMinutes(actualDurationMinutes);
        booking.setEndBattery(endBattery);
        if (payload != null) {
            booking.setPostChargeEvidenceImages(toJsonListSafe(payload.get("evidenceImages")));
            booking.setPostChargeEvidenceVideos(toJsonListSafe(payload.get("evidenceVideos")));
            booking.setPostChargeNotes(asString(payload.get("notes")));
        }

        // Release port immediately so freed slot can be booked by others (Section X.1 Early End)
        releasePortAfterSession(port, bookingId, now);

        // If abnormal battery confirmed: NEVER alter customer's entered value; put into PENDING_VERIFICATION
        if (isAbnormal) {
            booking.setAbnormalBatteryFlag(Boolean.TRUE);
            booking.setAbnormalBatteryReason(abnormalReason.trim());
            booking.setEnergyConsumedKwh(BigDecimal.ZERO);
            booking.setEnergyIsEstimated(Boolean.TRUE);
            booking.setActualEnergyFee(BigDecimal.ZERO);
            booking.setBookingStatus(BookingStatus.COMPLETED);
            booking.setSessionStatus(ChargingSessionStatus.PENDING_VERIFICATION);
            booking.setUpdatedAt(now);
            Booking saved = bookingRepository.save(booking);

            recordAudit("SESSION", bookingId, "ABNORMAL_BATTERY_PENDING_VERIFICATION", userId, "CUSTOMER",
                    "DEMO_CUSTOMER_SESSION", "Khách xác nhận pin sau (" + endBattery + "%) < pin trước (" + startBattery + "%): " + abnormalReason,
                    before, toJsonSafe(summarizeBooking(saved)));

            Map<String, Object> abnormalResp = new LinkedHashMap<>();
            abnormalResp.put("booking", saved);
            abnormalResp.put("pendingVerification", true);
            abnormalResp.put("message", "Dữ liệu pin bất thường đã được lưu nguyên trạng và chuyển phiên sang trạng thái Chờ xác minh (Pending Verification) để Staff/Admin đối chiếu.");
            return abnormalResp;
        }

        // Normal completion: compute estimated kWh from vehicle battery capacity * delta %
        BigDecimal capacity = booking.getVehicle() != null
                ? resolveBatteryCapacity(booking.getVehicle().getModel())
                : new BigDecimal("60.00");
        BigDecimal deltaPercent = startBattery != null ? endBattery.subtract(startBattery).max(BigDecimal.ZERO) : BigDecimal.ZERO;
        BigDecimal estimatedActualKwh = capacity.multiply(deltaPercent).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);

        BigDecimal pricePerKwh = booking.getSnapshotPricePerKwh() != null ? booking.getSnapshotPricePerKwh() : port.getPricePerKwh();
        BigDecimal idleRate = booking.getSnapshotIdleFeePerMinute() != null ? booking.getSnapshotIdleFeePerMinute() : port.getIdleFeePerMinute();
        int graceMinutes = booking.getSnapshotOvertimeGraceMinutes() != null
                ? booking.getSnapshotOvertimeGraceMinutes()
                : resolvePortGraceMinutes(port, getActivePolicy());

        // Overtime calculation: ONLY minutes strictly beyond endTime + graceMinutes (15 min)
        long overstayMinutes = 0L;
        LocalDateTime graceEnd = booking.getEndTime().plusMinutes(graceMinutes);
        if (now.isAfter(graceEnd)) {
            long secs = Duration.between(graceEnd, now).getSeconds();
            overstayMinutes = Math.max(1L, (secs + 59) / 60);
        }
        BigDecimal idleFee = BigDecimal.valueOf(overstayMinutes).multiply(idleRate).setScale(0, RoundingMode.HALF_UP);

        // Slot fee stays at booked slotFee policy (early end frees slot without auto-cutting slotFee, Section X.1)
        BigDecimal slotFee = nvl(booking.getSlotFee());
        BigDecimal actualEnergyFee = estimatedActualKwh.multiply(pricePerKwh).setScale(0, RoundingMode.HALF_UP);
        BigDecimal lateDeduction = nvl(booking.getLateArrivalDeduction());
        BigDecimal depositAmt = nvl(booking.getDepositAmount());
        BigDecimal prepaidTotal = nvl(booking.getPrepaidTotal());

        // Total actual cost = slotFee + actualEnergyFee + idleFee + lateArrivalDeduction
        BigDecimal totalChargeableCost = slotFee.add(actualEnergyFee).add(idleFee).add(lateDeduction);
        BigDecimal netBalance = prepaidTotal.subtract(totalChargeableCost);

        BigDecimal refundAmount = BigDecimal.ZERO;
        BigDecimal additionalDue = BigDecimal.ZERO;
        ChargingPaymentStatus finalPayStatus;

        if (netBalance.compareTo(BigDecimal.ZERO) > 0) {
            refundAmount = netBalance;
            BigDecimal totalDeductions = lateDeduction.add(idleFee);
            finalPayStatus = totalDeductions.compareTo(BigDecimal.ZERO) > 0
                    ? ChargingPaymentStatus.PARTIALLY_REFUNDED
                    : ChargingPaymentStatus.REFUNDED;

            Payment refundPay = new Payment();
            refundPay.setBooking(booking);
            refundPay.setPaymentType(PaymentType.CHARGING_REFUND);
            refundPay.setMethod(PaymentMethod.E_WALLET);
            refundPay.setAmount(refundAmount);
            refundPay.setPaymentDate(now);
            refundPay.setRefundDate(now);
            refundPay.setStatus(finalPayStatus == ChargingPaymentStatus.REFUNDED ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
            refundPay.setTransactionRef("DEMO-REF-" + bookingId + "-" + (System.currentTimeMillis() % 10000));
            refundPay.setNotes("Hoàn cọc & chênh lệch điện năng mô phỏng sau đối soát phiên sạc");
            refundPay.setIsDemoTransaction(Boolean.TRUE);
            refundPay.setCreatedByUserId(userId);
            refundPay.setUpdatedAt(now);
            paymentRepository.save(refundPay);
        } else if (netBalance.compareTo(BigDecimal.ZERO) < 0) {
            additionalDue = netBalance.abs();
            booking.setDepositForfeitedAmount(depositAmt);
            finalPayStatus = ChargingPaymentStatus.FULLY_DEDUCTED;

            Payment extraPay = new Payment();
            extraPay.setBooking(booking);
            extraPay.setPaymentType(PaymentType.CHARGING_ADDITIONAL);
            extraPay.setMethod(PaymentMethod.E_WALLET);
            extraPay.setAmount(additionalDue);
            extraPay.setPaymentDate(now);
            extraPay.setStatus(PaymentStatus.PENDING);
            extraPay.setTransactionRef("DEMO-ADD-" + bookingId + "-" + (System.currentTimeMillis() % 10000));
            extraPay.setNotes("Khoản cần thanh toán bổ sung mô phỏng (điện phát sinh / phí quá giờ vượt quá tiền cọc)");
            extraPay.setIsDemoTransaction(Boolean.TRUE);
            extraPay.setCreatedByUserId(userId);
            extraPay.setUpdatedAt(now);
            paymentRepository.save(extraPay);
        } else {
            finalPayStatus = ChargingPaymentStatus.PAID;
        }

        booking.setEnergyConsumedKwh(estimatedActualKwh);
        booking.setEnergyIsEstimated(Boolean.TRUE);
        booking.setActualEnergyFee(actualEnergyFee);
        booking.setOverstayMinutes((int) overstayMinutes);
        booking.setIdleFee(idleFee);
        booking.setRefundAmount(refundAmount);
        booking.setAdditionalDueAmount(additionalDue);
        booking.setTotalPrice(slotFee.add(actualEnergyFee).add(idleFee));
        booking.setBookingStatus(BookingStatus.COMPLETED);
        booking.setSessionStatus(ChargingSessionStatus.COMPLETED);
        booking.setPaymentStatus(finalPayStatus);
        booking.setUpdatedAt(now);

        // Update vehicle battery level
        if (booking.getVehicle() != null) {
            Vehicle vehicle = booking.getVehicle();
            vehicle.setBatteryLevel(endBattery);
            vehicleRepository.save(vehicle);
        }

        // Mark held deposit payment as settled
        List<Payment> bookingPayments = paymentRepository.findByBookingBookingId(bookingId);
        for (Payment p : bookingPayments) {
            if (p.getPaymentType() == PaymentType.CHARGING_DEPOSIT && p.getStatus() == PaymentStatus.HELD) {
                if (additionalDue.compareTo(BigDecimal.ZERO) > 0) {
                    p.setStatus(PaymentStatus.FULLY_DEDUCTED);
                } else if (lateDeduction.add(idleFee).compareTo(BigDecimal.ZERO) > 0) {
                    p.setStatus(PaymentStatus.PARTIALLY_REFUNDED);
                    p.setRefundDate(now);
                } else {
                    p.setStatus(PaymentStatus.REFUNDED);
                    p.setRefundDate(now);
                }
                p.setUpdatedAt(now);
                paymentRepository.save(p);
            }
        }

        Booking saved = bookingRepository.save(booking);
        boolean endedEarly = now.isBefore(booking.getEndTime());

        recordAudit("SESSION", bookingId, "SESSION_COMPLETED", userId, "CUSTOMER",
                "DEMO_CUSTOMER_SESSION",
                (endedEarly ? "Kết thúc sớm và giải phóng slot. " : "")
                        + "Pin " + startBattery + "% -> " + endBattery + "%, ước tính " + estimatedActualKwh + " kWh, quá giờ " + overstayMinutes + "p",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> reconciliation = new LinkedHashMap<>();
        reconciliation.put("slotFee", slotFee);
        reconciliation.put("estimatedEnergyFee", nvl(booking.getEstimatedEnergyFee()));
        reconciliation.put("actualEnergyFee", actualEnergyFee);
        reconciliation.put("estimatedActualKwh", estimatedActualKwh);
        reconciliation.put("energyIsEstimated", true);
        reconciliation.put("depositAmount", depositAmt);
        reconciliation.put("lateArrivalDeduction", lateDeduction);
        reconciliation.put("overstayMinutes", overstayMinutes);
        reconciliation.put("idleFee", idleFee);
        reconciliation.put("prepaidTotal", prepaidTotal);
        reconciliation.put("totalChargeableCost", totalChargeableCost);
        reconciliation.put("refundAmount", refundAmount);
        reconciliation.put("additionalDueAmount", additionalDue);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("endedEarly", endedEarly);
        resp.put("slotReleased", true);
        resp.put("pendingVerification", false);
        resp.put("reconciliation", reconciliation);
        return resp;
    }

    // ==================== 6. CANCELLATION, NO-SHOW, UNCLOSED SESSION ====================

    @Override
    @Transactional
    public Map<String, Object> cancelRegistration(Integer bookingId, Integer actorUserId, String reason) {
        LocalDateTime now = nowVn();
        Booking booking = getBookingOrThrow(bookingId);
        User actor = userService.getUserById(actorUserId);
        boolean isPrivileged = actor.getRole() == UserRole.ADMIN || actor.getRole() == UserRole.STAFF;
        if (!isPrivileged && !booking.getUser().getUserId().equals(actorUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền hủy đăng ký của khách hàng khác");
        }
        if (booking.getBookingStatus() == BookingStatus.IN_PROGRESS || booking.getBookingStatus() == BookingStatus.CHARGING) {
            throw new IllegalStateException("Không thể hủy phiên sạc đang hoạt động");
        }
        if (booking.getBookingStatus() == BookingStatus.COMPLETED
                || booking.getBookingStatus() == BookingStatus.CANCELLED
                || booking.getBookingStatus() == BookingStatus.NO_SHOW
                || booking.getBookingStatus() == BookingStatus.EXPIRED) {
            throw new IllegalStateException("Đăng ký đã ở trạng thái kết thúc: " + booking.getBookingStatus());
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do hủy đăng ký trạm sạc");
        }

        ChargingPolicyConfig policy = getActivePolicy();
        String before = toJsonSafe(summarizeBooking(booking));

        BigDecimal depositAmt = nvl(booking.getDepositAmount());
        BigDecimal slotFee = nvl(booking.getSlotFee());
        BigDecimal estEnergyFee = nvl(booking.getEstimatedEnergyFee());
        BigDecimal refundAmount = BigDecimal.ZERO;
        BigDecimal forfeitedDeposit = BigDecimal.ZERO;
        String refundTier;

        if (booking.getBookingStatus() == BookingStatus.PENDING_PAYMENT) {
            refundTier = "NO_PAYMENT_YET";
            booking.setPaymentStatus(ChargingPaymentStatus.FAILED);
        } else {
            long minutesBeforeStart = Duration.between(now, booking.getStartTime()).toMinutes();
            if (minutesBeforeStart >= policy.getFullRefundBeforeMinutes()) {
                refundTier = "FULL_REFUND";
                refundAmount = depositAmt.add(slotFee).add(estEnergyFee);
                booking.setPaymentStatus(ChargingPaymentStatus.REFUNDED);
            } else if (minutesBeforeStart >= policy.getPartialRefundBeforeMinutes()) {
                refundTier = "PARTIAL_REFUND";
                BigDecimal depositRefund = depositAmt.multiply(policy.getPartialRefundRate()).setScale(0, RoundingMode.HALF_UP);
                forfeitedDeposit = depositAmt.subtract(depositRefund);
                refundAmount = depositRefund.add(estEnergyFee);
                booking.setPaymentStatus(ChargingPaymentStatus.PARTIALLY_REFUNDED);
            } else {
                refundTier = "NO_DEPOSIT_REFUND";
                forfeitedDeposit = depositAmt;
                refundAmount = estEnergyFee; // unused electricity refunded, deposit & slot fee forfeited
                booking.setPaymentStatus(refundAmount.compareTo(BigDecimal.ZERO) > 0
                        ? ChargingPaymentStatus.PARTIALLY_REFUNDED
                        : ChargingPaymentStatus.FULLY_DEDUCTED);
            }

            if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
                Payment refPay = new Payment();
                refPay.setBooking(booking);
                refPay.setPaymentType(PaymentType.CHARGING_REFUND);
                refPay.setMethod(PaymentMethod.E_WALLET);
                refPay.setAmount(refundAmount);
                refPay.setPaymentDate(now);
                refPay.setRefundDate(now);
                refPay.setStatus(forfeitedDeposit.compareTo(BigDecimal.ZERO) > 0
                        ? PaymentStatus.PARTIALLY_REFUNDED : PaymentStatus.REFUNDED);
                refPay.setTransactionRef("DEMO-CXL-REF-" + bookingId + "-" + (System.currentTimeMillis() % 10000));
                refPay.setNotes("Hoàn tiền hủy đăng ký (" + refundTier + "): " + reason.trim());
                refPay.setIsDemoTransaction(Boolean.TRUE);
                refPay.setCreatedByUserId(actorUserId);
                refPay.setUpdatedAt(now);
                paymentRepository.save(refPay);
            }
            if (forfeitedDeposit.compareTo(BigDecimal.ZERO) > 0) {
                Payment dedPay = new Payment();
                dedPay.setBooking(booking);
                dedPay.setPaymentType(PaymentType.CHARGING_DEDUCTION);
                dedPay.setMethod(PaymentMethod.E_WALLET);
                dedPay.setAmount(forfeitedDeposit);
                dedPay.setPaymentDate(now);
                dedPay.setStatus(forfeitedDeposit.compareTo(depositAmt) >= 0
                        ? PaymentStatus.FULLY_DEDUCTED : PaymentStatus.PARTIALLY_DEDUCTED);
                dedPay.setTransactionRef("DEMO-CXL-DED-" + bookingId + "-" + (System.currentTimeMillis() % 10000));
                dedPay.setNotes("Khấu trừ cọc do hủy sát giờ (" + refundTier + "): " + reason.trim());
                dedPay.setIsDemoTransaction(Boolean.TRUE);
                dedPay.setCreatedByUserId(actorUserId);
                dedPay.setUpdatedAt(now);
                paymentRepository.save(dedPay);
            }
            updateHeldDepositPaymentStatus(bookingId,
                    forfeitedDeposit.compareTo(BigDecimal.ZERO) == 0 ? PaymentStatus.REFUNDED
                            : (forfeitedDeposit.compareTo(depositAmt) >= 0 ? PaymentStatus.FORFEITED : PaymentStatus.PARTIALLY_REFUNDED),
                    now);
        }

        booking.setBookingStatus(BookingStatus.CANCELLED);
        booking.setRefundAmount(refundAmount);
        booking.setDepositForfeitedAmount(forfeitedDeposit);
        booking.setCancelReason(reason.trim());
        booking.setCancelledBy(actor.getRole().name() + ":" + actor.getName());
        booking.setCancelledAt(now);
        booking.setUpdatedAt(now);
        Booking saved = bookingRepository.save(booking);

        if (booking.getPort() != null && booking.getPort().getStatus() == ChargingPortStatus.RESERVED) {
            releasePortAfterSession(booking.getPort(), bookingId, now);
        }

        recordAudit("BOOKING", bookingId, "BOOKING_CANCELLED", actorUserId, actor.getRole().name(),
                "CANCELLATION_POLICY", reason.trim() + " [" + refundTier + "]",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("refundTier", refundTier);
        resp.put("refundAmount", refundAmount);
        resp.put("forfeitedDeposit", forfeitedDeposit);
        resp.put("countedAsViolation", false);
        return resp;
    }

    @Override
    @Transactional
    public Map<String, Object> processNoShow(Integer bookingId, Integer actorUserId, String reason, LocalDateTime referenceNow) {
        LocalDateTime now = referenceNow != null ? referenceNow : nowVn();
        User actor = userService.getUserById(actorUserId);
        if (actor.getRole() != UserRole.STAFF && actor.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Staff hoặc Admin mới có quyền xác nhận No-show");
        }

        Booking booking = getBookingOrThrow(bookingId);
        ChargingPolicyConfig policy = getActivePolicy();

        // Section VII.3: NEVER mark No-show if already checked in!
        if (booking.getCheckedInAt() != null || booking.getBookingStatus() == BookingStatus.CHECKED_IN
                || booking.getBookingStatus() == BookingStatus.IN_PROGRESS || booking.getBookingStatus() == BookingStatus.CHARGING) {
            throw new IllegalStateException("Khách hàng đã Check-in hợp lệ, không được phép đánh dấu No-show!");
        }
        if (booking.getBookingStatus() != BookingStatus.CONFIRMED) {
            throw new IllegalStateException("Chỉ xử lý No-show cho đăng ký ở trạng thái Đã xác nhận (CONFIRMED). Hiện tại: " + booking.getBookingStatus());
        }
        LocalDateTime deadline = booking.getStartTime().plusMinutes(policy.getNoShowGraceMinutes());
        if (now.isBefore(deadline)) {
            throw new IllegalStateException("Chưa hết thời gian chờ (" + policy.getNoShowGraceMinutes()
                    + " phút sau giờ hẹn, tới " + deadline.format(SLOT_FMT) + "), chưa thể đánh dấu No-show");
        }

        String before = toJsonSafe(summarizeBooking(booking));
        BigDecimal depositAmt = nvl(booking.getDepositAmount());
        String resolvedReason = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Khách không đến check-in sau " + policy.getNoShowGraceMinutes() + " phút chờ";

        booking.setBookingStatus(BookingStatus.NO_SHOW);
        booking.setSessionStatus(ChargingSessionStatus.NOT_STARTED);
        booking.setDepositForfeitedAmount(depositAmt);
        booking.setRefundAmount(BigDecimal.ZERO);
        booking.setPaymentStatus(ChargingPaymentStatus.FULLY_DEDUCTED);
        booking.setCancelReason(resolvedReason);
        booking.setStaff(actor);
        booking.setUpdatedAt(now);
        Booking saved = bookingRepository.save(booking);

        if (depositAmt.compareTo(BigDecimal.ZERO) > 0) {
            Payment forfeitPay = new Payment();
            forfeitPay.setBooking(saved);
            forfeitPay.setPaymentType(PaymentType.CHARGING_DEDUCTION);
            forfeitPay.setMethod(PaymentMethod.E_WALLET);
            forfeitPay.setAmount(depositAmt);
            forfeitPay.setPaymentDate(now);
            forfeitPay.setStatus(PaymentStatus.FORFEITED);
            forfeitPay.setTransactionRef("DEMO-NOSHOW-" + bookingId + "-" + (System.currentTimeMillis() % 10000));
            forfeitPay.setNotes("Khấu trừ 100% tiền cọc do No-show: " + resolvedReason);
            forfeitPay.setIsDemoTransaction(Boolean.TRUE);
            forfeitPay.setCreatedByUserId(actorUserId);
            forfeitPay.setUpdatedAt(now);
            paymentRepository.save(forfeitPay);
        }
        updateHeldDepositPaymentStatus(bookingId, PaymentStatus.FORFEITED, now);

        if (booking.getPort() != null && booking.getPort().getStatus() == ChargingPortStatus.RESERVED) {
            releasePortAfterSession(booking.getPort(), bookingId, now);
        }

        // Apply 3-strike violation policy (NEVER locks user's login!)
        User customer = booking.getUser();
        int newStrikes = (customer.getChargingViolationCount() != null ? customer.getChargingViolationCount() : 0) + 1;
        customer.setChargingViolationCount(newStrikes);

        String actionTaken;
        int threshold = policy.getViolationSuspensionThreshold() != null ? policy.getViolationSuspensionThreshold() : 3;
        if (newStrikes >= threshold) {
            actionTaken = "TEMP_SUSPENDED";
            customer.setChargingBookingRestricted(Boolean.TRUE);
            customer.setChargingRestrictionStatus("SUSPENDED_PENDING_REVIEW");
            customer.setChargingRestrictionReason("Vi phạm No-show lần thứ " + newStrikes + " — tạm khóa quyền đăng ký trạm sạc chờ Admin xem xét.");
        } else if (newStrikes == 2) {
            actionTaken = "WARNING_2";
            customer.setChargingRestrictionStatus("WARNING_2");
        } else {
            actionTaken = "WARNING_1";
            customer.setChargingRestrictionStatus("WARNING_1");
        }
        userRepository.save(customer);

        ChargingViolationLog vlog = new ChargingViolationLog();
        vlog.setUser(customer);
        vlog.setBooking(saved);
        vlog.setViolationType("NO_SHOW");
        vlog.setStrikeNumber(newStrikes);
        vlog.setActionTaken(actionTaken);
        vlog.setCountedTowardLimit(Boolean.TRUE);
        vlog.setReason(resolvedReason);
        vlog.setActorUserId(actorUserId);
        vlog.setCreatedAt(now);
        vlog.setUpdatedAt(now);
        violationRepository.save(vlog);

        recordAudit("BOOKING", bookingId, "NO_SHOW_PROCESSED", actorUserId, actor.getRole().name(),
                "NO_SHOW_POLICY", resolvedReason + " (Vi phạm lần " + newStrikes + " -> " + actionTaken + ")",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("violation", vlog);
        resp.put("strikeNumber", newStrikes);
        resp.put("actionTaken", actionTaken);
        resp.put("chargingBookingRestricted", customer.getChargingBookingRestricted());
        resp.put("loginAccountStatus", customer.getStatus().name());
        return resp;
    }

    @Override
    @Transactional
    public Map<String, Object> handleUnclosedSession(Integer bookingId, Integer actorUserId, Map<String, Object> payload) {
        LocalDateTime now = parseOptionalDateTime(payload != null ? payload.get("simulatedNow") : null, nowVn());
        User actor = userService.getUserById(actorUserId);
        if (actor.getRole() != UserRole.STAFF && actor.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Staff hoặc Admin mới có quyền xử lý phiên sạc chưa kết thúc");
        }
        Booking booking = getBookingOrThrow(bookingId);
        if (booking.getSessionStatus() != ChargingSessionStatus.CHARGING
                && booking.getBookingStatus() != BookingStatus.IN_PROGRESS
                && booking.getBookingStatus() != BookingStatus.CHARGING) {
            throw new IllegalStateException("Phiên sạc không ở trạng thái đang hoạt động");
        }

        String before = toJsonSafe(summarizeBooking(booking));
        ChargingPort port = chargingPortRepository.findByIdForUpdate(booking.getPort().getPortId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc"));

        String note = payload != null && payload.get("reason") != null
                ? payload.get("reason").toString().trim()
                : "Khách bắt đầu sạc nhưng không bấm kết thúc phiên — Staff/Admin cưỡng chế đóng phiên và giải phóng trụ";
        BigDecimal observedEndBattery = payload != null && payload.get("endBattery") != null
                ? toDecimal(payload.get("endBattery"))
                : booking.getTargetBatteryPercent();

        int graceMinutes = booking.getSnapshotOvertimeGraceMinutes() != null ? booking.getSnapshotOvertimeGraceMinutes() : 15;
        long overstayMinutes = 0L;
        LocalDateTime graceEnd = booking.getEndTime().plusMinutes(graceMinutes);
        if (now.isAfter(graceEnd)) {
            overstayMinutes = Math.max(1L, (Duration.between(graceEnd, now).getSeconds() + 59) / 60);
        }
        BigDecimal idleRate = booking.getSnapshotIdleFeePerMinute() != null ? booking.getSnapshotIdleFeePerMinute() : port.getIdleFeePerMinute();
        BigDecimal idleFee = BigDecimal.valueOf(overstayMinutes).multiply(idleRate).setScale(0, RoundingMode.HALF_UP);

        LocalDateTime actualStart = booking.getActualStartTime() != null ? booking.getActualStartTime() : booking.getStartTime();
        booking.setActualEndTime(now);
        booking.setActualDurationMinutes((int) Math.max(1L, Duration.between(actualStart, now).toMinutes()));
        booking.setEndBattery(observedEndBattery);
        booking.setOverstayMinutes((int) overstayMinutes);
        booking.setIdleFee(idleFee);
        booking.setPostChargeNotes(note);
        booking.setSessionStatus(ChargingSessionStatus.INTERRUPTED);
        booking.setBookingStatus(BookingStatus.COMPLETED);
        booking.setStaff(actor);
        // Hold final refund pending verification/reconciliation if overstay occurred, or settle deposit deduction
        BigDecimal depositAmt = nvl(booking.getDepositAmount());
        BigDecimal deduct = idleFee.add(nvl(booking.getLateArrivalDeduction())).min(depositAmt);
        booking.setDepositForfeitedAmount(deduct);
        booking.setRefundAmount(depositAmt.subtract(deduct).max(BigDecimal.ZERO));
        booking.setPaymentStatus(deduct.compareTo(depositAmt) >= 0
                ? ChargingPaymentStatus.FULLY_DEDUCTED
                : (deduct.compareTo(BigDecimal.ZERO) > 0 ? ChargingPaymentStatus.PARTIALLY_DEDUCTED : ChargingPaymentStatus.PAID));
        booking.setTotalPrice(nvl(booking.getSlotFee()).add(nvl(booking.getEstimatedEnergyFee())).add(idleFee));
        booking.setUpdatedAt(now);
        Booking saved = bookingRepository.save(booking);

        releasePortAfterSession(port, bookingId, now);

        recordAudit("SESSION", bookingId, "UNCLOSED_SESSION_CLOSED_BY_STAFF", actorUserId, actor.getRole().name(),
                "STAFF_INTERVENTION", note + " (quá giờ " + overstayMinutes + "p, phí quá giờ " + idleFee + "đ)",
                before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("overstayMinutes", overstayMinutes);
        resp.put("idleFee", idleFee);
        resp.put("portReleased", true);
        return resp;
    }

    // ==================== 7. HOOKS: EARLY VEHICLE RETURN & PORT UNAVAILABLE ====================

    @Override
    @Transactional
    public List<Booking> cancelUnusedRegistrationsForVehicleReturn(Contract contract, User actor) {
        if (contract == null || contract.getContractId() == null) return Collections.emptyList();
        LocalDateTime now = nowVn();
        List<Booking> linkedByContract = bookingRepository.findByContractContractIdAndBookingStatusIn(
                contract.getContractId(), UNUSED_CANCELABLE_ON_RETURN);

        // Also check any unused registrations linked directly to same vehicle + customer
        Map<Integer, Booking> toCancelMap = new LinkedHashMap<>();
        for (Booking b : linkedByContract) toCancelMap.put(b.getBookingId(), b);

        if (contract.getVehicle() != null && contract.getUser() != null) {
            List<Booking> byVehicle = bookingRepository.findByVehicleVehicleIdAndBookingStatusIn(
                    contract.getVehicle().getVehicleId(), UNUSED_CANCELABLE_ON_RETURN);
            for (Booking b : byVehicle) {
                if (b.getUser() != null && b.getUser().getUserId().equals(contract.getUser().getUserId())) {
                    toCancelMap.put(b.getBookingId(), b);
                }
            }
        }

        List<Booking> cancelledList = new ArrayList<>();
        boolean isEarlyReturn = contract.getEndTime() != null && now.isBefore(contract.getEndTime());
        String reason = isEarlyReturn
                ? "Tự động hủy do khách trả xe sớm trước thời hạn hợp đồng #" + contract.getContractId()
                : "Tự động hủy lịch sạc chưa sử dụng do hợp đồng thuê xe #" + contract.getContractId() + " đã kết thúc/trả xe";

        for (Booking b : toCancelMap.values()) {
            String before = toJsonSafe(summarizeBooking(b));
            BigDecimal refundAmt = BigDecimal.ZERO;
            if (b.getBookingStatus() != BookingStatus.PENDING_PAYMENT) {
                refundAmt = nvl(b.getPrepaidTotal()).subtract(nvl(b.getDepositForfeitedAmount())).max(BigDecimal.ZERO);
                if (refundAmt.compareTo(BigDecimal.ZERO) > 0) {
                    Payment refPay = new Payment();
                    refPay.setBooking(b);
                    refPay.setPaymentType(PaymentType.CHARGING_REFUND);
                    refPay.setMethod(PaymentMethod.E_WALLET);
                    refPay.setAmount(refundAmt);
                    refPay.setPaymentDate(now);
                    refPay.setRefundDate(now);
                    refPay.setStatus(PaymentStatus.REFUNDED);
                    refPay.setTransactionRef("DEMO-RET-REF-" + b.getBookingId() + "-" + (System.currentTimeMillis() % 10000));
                    refPay.setNotes("Hoàn tiền theo chính sách tự động hủy khi trả xe (Hợp đồng #" + contract.getContractId() + ")");
                    refPay.setIsDemoTransaction(Boolean.TRUE);
                    refPay.setCreatedByUserId(actor != null ? actor.getUserId() : null);
                    refPay.setUpdatedAt(now);
                    paymentRepository.save(refPay);
                }
                updateHeldDepositPaymentStatus(b.getBookingId(), PaymentStatus.REFUNDED, now);
                b.setPaymentStatus(ChargingPaymentStatus.REFUNDED);
            } else {
                b.setPaymentStatus(ChargingPaymentStatus.FAILED);
            }

            b.setBookingStatus(BookingStatus.CANCELLED);
            b.setRefundAmount(refundAmt);
            b.setCancelReason(reason);
            b.setCancelledBy("SYSTEM_VEHICLE_RETURN");
            b.setCancelledAt(now);
            b.setUpdatedAt(now);
            Booking saved = bookingRepository.save(b);
            cancelledList.add(saved);

            if (b.getPort() != null && b.getPort().getStatus() == ChargingPortStatus.RESERVED) {
                releasePortAfterSession(b.getPort(), b.getBookingId(), now);
            }

            recordAudit("BOOKING", b.getBookingId(), "AUTO_CANCELLED_ON_VEHICLE_RETURN",
                    actor != null ? actor.getUserId() : null,
                    actor != null && actor.getRole() != null ? actor.getRole().name() : "SYSTEM",
                    "VEHICLE_RETURN_HOOK", reason, before, toJsonSafe(summarizeBooking(saved)));
        }
        return cancelledList;
    }

    @Override
    @Transactional
    public List<Booking> handlePortUnavailable(ChargingPort port, ChargingPortStatus oldStatus, ChargingPortStatus newStatus,
                                               User actor, String reason) {
        if (port == null || !UNAVAILABLE_PORT_STATUSES.contains(newStatus)) return Collections.emptyList();
        LocalDateTime now = nowVn();

        recordAudit("PORT", port.getPortId(), "PORT_STATUS_CHANGED",
                actor != null ? actor.getUserId() : null,
                actor != null && actor.getRole() != null ? actor.getRole().name() : "ADMIN",
                "PORT_MANAGEMENT",
                reason != null && !reason.isBlank() ? reason : "Trụ sạc chuyển sang trạng thái " + newStatus.getValue(),
                oldStatus != null ? oldStatus.name() : null, newStatus.name());

        List<Booking> affected = bookingRepository.findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(
                port.getPortId(), ACTIVE_SLOT_STATUSES);
        List<Booking> processed = new ArrayList<>();
        String cancelNote = "Trụ sạc " + port.getPortCode() + " tạm ngừng hoạt động (" + newStatus.getValue()
                + "). Hoàn 100% tiền đã thanh toán & tiền cọc, không tính vi phạm khách hàng.";

        for (Booking b : affected) {
            String before = toJsonSafe(summarizeBooking(b));
            BigDecimal fullRefund = b.getBookingStatus() == BookingStatus.PENDING_PAYMENT
                    ? BigDecimal.ZERO
                    : nvl(b.getPrepaidTotal());

            if (fullRefund.compareTo(BigDecimal.ZERO) > 0) {
                Payment refPay = new Payment();
                refPay.setBooking(b);
                refPay.setPaymentType(PaymentType.CHARGING_REFUND);
                refPay.setMethod(PaymentMethod.E_WALLET);
                refPay.setAmount(fullRefund);
                refPay.setPaymentDate(now);
                refPay.setRefundDate(now);
                refPay.setStatus(PaymentStatus.REFUNDED);
                refPay.setTransactionRef("DEMO-PORT-REF-" + b.getBookingId() + "-" + (System.currentTimeMillis() % 10000));
                refPay.setNotes(cancelNote);
                refPay.setIsDemoTransaction(Boolean.TRUE);
                refPay.setCreatedByUserId(actor != null ? actor.getUserId() : null);
                refPay.setUpdatedAt(now);
                paymentRepository.save(refPay);
                updateHeldDepositPaymentStatus(b.getBookingId(), PaymentStatus.REFUNDED, now);
                b.setPaymentStatus(ChargingPaymentStatus.REFUNDED);
            } else {
                b.setPaymentStatus(ChargingPaymentStatus.FAILED);
            }

            if (b.getSessionStatus() == ChargingSessionStatus.CHARGING) {
                b.setSessionStatus(ChargingSessionStatus.INTERRUPTED);
                b.setActualEndTime(now);
            }
            b.setBookingStatus(BookingStatus.CANCELLED);
            b.setRefundAmount(fullRefund);
            b.setDepositForfeitedAmount(BigDecimal.ZERO);
            b.setCancelReason(cancelNote);
            b.setCancelledBy("SYSTEM_PORT_SUSPENDED");
            b.setCancelledAt(now);
            b.setUpdatedAt(now);
            Booking saved = bookingRepository.save(b);
            processed.add(saved);

            recordAudit("BOOKING", b.getBookingId(), "AUTO_CANCELLED_PORT_SUSPENDED",
                    actor != null ? actor.getUserId() : null,
                    actor != null && actor.getRole() != null ? actor.getRole().name() : "ADMIN",
                    "STATION_FAULT", cancelNote, before, toJsonSafe(summarizeBooking(saved)));
        }
        return processed;
    }

    // ==================== 8. HISTORY, MONITORING & ADMIN DECISIONS ====================

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getRegistrationDetail(Integer bookingId, Integer requesterId, String requesterRole) {
        Booking booking = getBookingOrThrow(bookingId);
        boolean isPrivileged = "ADMIN".equalsIgnoreCase(requesterRole) || "STAFF".equalsIgnoreCase(requesterRole);
        if (!isPrivileged && (requesterId == null || !booking.getUser().getUserId().equals(requesterId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ được xem thông tin đăng ký trạm sạc của chính mình");
        }

        // Check if next slot on this port is already booked (useful for UI extend warning)
        LocalDateTime now = nowVn();
        List<Booking> upcomingNext = bookingRepository
                .findUpcomingPortBookingsAfter(booking.getPort().getPortId(), bookingId, booking.getEndTime(), ACTIVE_SLOT_STATUSES)
                .stream()
                .filter(b -> b.getBookingStatus() != BookingStatus.PENDING_PAYMENT
                        || (b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isAfter(now)))
                .toList();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("booking", booking);
        res.put("payments", paymentRepository.findByBookingBookingId(bookingId));
        res.put("violations", violationRepository.findByBookingBookingIdOrderByCreatedAtDesc(bookingId));
        res.put("auditLogs", auditRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("BOOKING", bookingId));
        res.put("sessionAuditLogs", auditRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("SESSION", bookingId));
        res.put("nextSlotBooking", upcomingNext.isEmpty() ? null : Map.of(
                "bookingId", upcomingNext.get(0).getBookingId(),
                "startTime", upcomingNext.get(0).getStartTime(),
                "endTime", upcomingNext.get(0).getEndTime()
        ));
        res.put("cancellationPolicy", buildCancellationPolicyText(getActivePolicy()));
        return res;
    }

    @Override
    @Transactional
    public Map<String, Object> getCustomerChargingHistory(Integer userId) {
        expireStaleHolds();
        User customer = userService.getUserById(userId);
        List<Booking> bookings = bookingRepository.findByUserUserIdOrderByCreatedAtDesc(userId);
        List<ChargingViolationLog> violations = violationRepository.findByUserUserIdOrderByCreatedAtDesc(userId);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("bookings", bookings);
        res.put("violations", violations);
        res.put("chargingViolationCount", customer.getChargingViolationCount() != null ? customer.getChargingViolationCount() : 0);
        res.put("chargingBookingRestricted", Boolean.TRUE.equals(customer.getChargingBookingRestricted()));
        res.put("chargingRestrictionStatus", customer.getChargingRestrictionStatus() != null ? customer.getChargingRestrictionStatus() : "NONE");
        res.put("chargingRestrictionReason", customer.getChargingRestrictionReason());
        return res;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getVehicleChargingHistory(Integer vehicleId) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe #" + vehicleId));
        List<Booking> bookings = bookingRepository.findByVehicleVehicleIdOrderByStartTimeDesc(vehicleId);

        List<String> stationsUsed = bookings.stream()
                .map(b -> b.getStation() != null ? b.getStation().getName() : null)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        BigDecimal totalCost = bookings.stream()
                .filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED)
                .map(b -> nvl(b.getTotalPrice()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalEnergy = bookings.stream()
                .filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED)
                .map(b -> nvl(b.getEnergyConsumedKwh()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("vehicle", vehicle);
        res.put("totalSessions", bookings.size());
        res.put("completedSessions", bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED).count());
        res.put("stationsUsed", stationsUsed);
        res.put("totalEstimatedEnergyKwh", totalEnergy);
        res.put("totalChargingCost", totalCost);
        res.put("sessions", bookings);
        return res;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getStationChargingHistory(Integer stationId) {
        Station station = stationRepository.findById(stationId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trạm #" + stationId));
        List<Booking> bookings = bookingRepository.findByStationStationId(stationId).stream()
                .sorted(Comparator.comparing(Booking::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        long completed = bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED).count();
        long cancelled = bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.CANCELLED).count();
        long noShow = bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.NO_SHOW).count();

        BigDecimal slotRevenue = bookings.stream()
                .filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED)
                .map(b -> nvl(b.getSlotFee()).compareTo(BigDecimal.ZERO) > 0 ? nvl(b.getSlotFee()) : nvl(b.getEstimatedPrice()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal energyRevenue = bookings.stream()
                .filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED)
                .map(b -> nvl(b.getActualEnergyFee()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal overtimeRevenue = bookings.stream()
                .filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED)
                .map(b -> nvl(b.getIdleFee()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<String> uniqueCustomers = bookings.stream()
                .map(b -> b.getUser() != null ? b.getUser().getName() : null)
                .filter(Objects::nonNull).distinct().toList();

        List<String> uniqueVehicles = bookings.stream()
                .map(Booking::getVehiclePlate)
                .filter(Objects::nonNull).distinct().toList();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("station", station);
        res.put("totalRegistrations", bookings.size());
        res.put("completedSessions", completed);
        res.put("cancelledRegistrations", cancelled);
        res.put("noShowCount", noShow);
        res.put("slotFeeRevenue", slotRevenue);
        res.put("energyFeeRevenue", energyRevenue);
        res.put("overtimeFeeRevenue", overtimeRevenue);
        res.put("customers", uniqueCustomers);
        res.put("vehicles", uniqueVehicles);
        res.put("sessions", bookings);
        return res;
    }

    @Override
    @Transactional
    public Map<String, Object> getStaffMonitoringOverview(Integer staffId, Integer stationIdFilter, String statusFilter) {
        expireStaleHolds();
        User staff = userService.getUserById(staffId);
        if (staff.getRole() != UserRole.STAFF && staff.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Staff hoặc Admin mới có quyền theo dõi trạm sạc");
        }
        Integer effectiveStationId = staff.getRole() == UserRole.STAFF && staff.getStation() != null
                ? staff.getStation().getStationId()
                : stationIdFilter;

        List<Booking> allBookings = effectiveStationId != null
                ? bookingRepository.findByStationStationId(effectiveStationId)
                : bookingRepository.findAll();

        List<ChargingPort> ports = effectiveStationId != null
                ? chargingPortRepository.findByStationStationId(effectiveStationId)
                : chargingPortRepository.findAll();

        BookingStatus filterEnum = (statusFilter != null && !statusFilter.isBlank())
                ? BookingStatus.fromString(statusFilter)
                : null;

        List<Booking> filtered = allBookings.stream()
                .filter(b -> filterEnum == null || b.getBookingStatus() == filterEnum)
                .sorted(Comparator.comparing(Booking::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        List<Booking> anomalies = allBookings.stream()
                .filter(b -> Boolean.TRUE.equals(b.getAbnormalBatteryFlag())
                        || b.getSessionStatus() == ChargingSessionStatus.PENDING_VERIFICATION
                        || b.getBookingStatus() == BookingStatus.NO_SHOW
                        || (b.getLateMinutes() != null && b.getLateMinutes() > 0)
                        || (b.getSessionStatus() == ChargingSessionStatus.CHARGING
                            && b.getEndTime() != null && nowVn().isAfter(b.getEndTime())))
                .toList();

        List<Payment> chargingPayments = paymentRepository.findAll().stream()
                .filter(p -> p.getBooking() != null
                        && (effectiveStationId == null
                            || (p.getBooking().getStation() != null
                                && effectiveStationId.equals(p.getBooking().getStation().getStationId()))))
                .sorted(Comparator.comparing(Payment::getPaymentDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(50)
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRegistrations", allBookings.size());
        summary.put("pendingPayment", allBookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.PENDING_PAYMENT).count());
        summary.put("confirmed", allBookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.CONFIRMED).count());
        summary.put("checkedIn", allBookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.CHECKED_IN).count());
        summary.put("chargingNow", allBookings.stream().filter(b -> b.getSessionStatus() == ChargingSessionStatus.CHARGING || b.getBookingStatus() == BookingStatus.IN_PROGRESS || b.getBookingStatus() == BookingStatus.CHARGING).count());
        summary.put("completed", allBookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED).count());
        summary.put("noShow", allBookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.NO_SHOW).count());
        summary.put("pendingVerification", allBookings.stream().filter(b -> b.getSessionStatus() == ChargingSessionStatus.PENDING_VERIFICATION).count());
        summary.put("lateArrivals", allBookings.stream().filter(b -> b.getLateMinutes() != null && b.getLateMinutes() > 0).count());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("stationId", effectiveStationId);
        resp.put("summary", summary);
        resp.put("ports", ports);
        resp.put("bookings", filtered);
        resp.put("anomalies", anomalies);
        resp.put("payments", chargingPayments);
        resp.put("policy", getActivePolicy());
        return resp;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getViolationOverview() {
        List<User> usersWithViolations = userRepository.findAll().stream()
                .filter(u -> (u.getChargingViolationCount() != null && u.getChargingViolationCount() > 0)
                        || Boolean.TRUE.equals(u.getChargingBookingRestricted()))
                .toList();

        return usersWithViolations.stream().map(u -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", u.getUserId());
            item.put("name", u.getName());
            item.put("email", u.getEmail());
            item.put("phone", u.getPhone());
            item.put("loginStatus", u.getStatus() != null ? u.getStatus().name() : null);
            item.put("chargingViolationCount", u.getChargingViolationCount() != null ? u.getChargingViolationCount() : 0);
            item.put("chargingBookingRestricted", Boolean.TRUE.equals(u.getChargingBookingRestricted()));
            item.put("chargingRestrictionStatus", u.getChargingRestrictionStatus());
            item.put("chargingRestrictionReason", u.getChargingRestrictionReason());
            item.put("logs", violationRepository.findByUserUserIdOrderByCreatedAtDesc(u.getUserId()));
            return item;
        }).toList();
    }

    @Override
    @Transactional
    public Map<String, Object> updateCustomerRestriction(Integer adminId, Integer targetUserId, String action, String reason) {
        User admin = userService.getUserById(adminId);
        if (admin.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Admin mới có quyền mở khóa hoặc khóa hẳn quyền đăng ký trạm sạc");
        }
        User target = userService.getUserById(targetUserId);
        if (action == null || action.isBlank()) {
            throw new IllegalArgumentException("Vui lòng chọn hành động (RESTORE hoặc PERMANENT_BLOCK)");
        }
        String normalized = action.trim().toUpperCase();
        String resolvedReason = (reason != null && !reason.isBlank()) ? reason.trim() : "Quyết định bởi Admin " + admin.getName();
        LocalDateTime now = nowVn();

        Map<String, Object> beforeMap = Map.of(
                "chargingViolationCount", target.getChargingViolationCount() != null ? target.getChargingViolationCount() : 0,
                "chargingBookingRestricted", Boolean.TRUE.equals(target.getChargingBookingRestricted()),
                "chargingRestrictionStatus", target.getChargingRestrictionStatus() != null ? target.getChargingRestrictionStatus() : "NONE"
        );

        String actionTaken;
        if ("RESTORE".equals(normalized) || "UNBLOCK".equals(normalized)) {
            target.setChargingBookingRestricted(Boolean.FALSE);
            target.setChargingRestrictionStatus("NONE");
            target.setChargingRestrictionReason(null);
            target.setChargingViolationCount(0);
            actionTaken = "ADMIN_RESTORED";
        } else if ("PERMANENT_BLOCK".equals(normalized) || "BLOCK".equals(normalized)) {
            target.setChargingBookingRestricted(Boolean.TRUE);
            target.setChargingRestrictionStatus("PERMANENTLY_BLOCKED");
            target.setChargingRestrictionReason(resolvedReason);
            actionTaken = "ADMIN_PERMANENT_BLOCK";
        } else {
            throw new IllegalArgumentException("Hành động không hợp lệ: " + action + " (chỉ hỗ trợ RESTORE hoặc PERMANENT_BLOCK)");
        }
        userRepository.save(target);

        ChargingViolationLog vlog = new ChargingViolationLog();
        vlog.setUser(target);
        vlog.setViolationType("ADMIN_DECISION");
        vlog.setStrikeNumber(target.getChargingViolationCount() != null ? target.getChargingViolationCount() : 0);
        vlog.setActionTaken(actionTaken);
        vlog.setCountedTowardLimit(Boolean.FALSE);
        vlog.setReason(resolvedReason);
        vlog.setActorUserId(adminId);
        vlog.setDataSource("ADMIN_REVIEW");
        vlog.setCreatedAt(now);
        vlog.setUpdatedAt(now);
        violationRepository.save(vlog);

        Map<String, Object> afterMap = Map.of(
                "chargingViolationCount", target.getChargingViolationCount(),
                "chargingBookingRestricted", target.getChargingBookingRestricted(),
                "chargingRestrictionStatus", target.getChargingRestrictionStatus()
        );
        recordAudit("VIOLATION", targetUserId, actionTaken, adminId, "ADMIN", "ADMIN_REVIEW",
                resolvedReason, toJsonSafe(beforeMap), toJsonSafe(afterMap));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("userId", target.getUserId());
        resp.put("chargingBookingRestricted", target.getChargingBookingRestricted());
        resp.put("chargingRestrictionStatus", target.getChargingRestrictionStatus());
        resp.put("chargingViolationCount", target.getChargingViolationCount());
        resp.put("loginStatus", target.getStatus().name());
        resp.put("log", vlog);
        return resp;
    }

    @Override
    @Transactional
    public Map<String, Object> adminResolveExceptionRefund(Integer adminId, Integer bookingId, Map<String, Object> payload) {
        User admin = userService.getUserById(adminId);
        if (admin.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Admin mới có quyền duyệt hoàn cọc ngoại lệ");
        }
        Booking booking = getBookingOrThrow(bookingId);
        String reason = asString(payload.get("reason"));
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng ghi rõ lý do duyệt hoàn cọc ngoại lệ / xác minh");
        }
        BigDecimal refundAmount = payload.get("refundAmount") != null ? toDecimal(payload.get("refundAmount")) : BigDecimal.ZERO;
        if (refundAmount.compareTo(BigDecimal.ZERO) < 0 || refundAmount.compareTo(nvl(booking.getPrepaidTotal())) > 0) {
            throw new IllegalArgumentException("Số tiền hoàn ngoại lệ phải từ 0 đến tổng đã thanh toán (" + booking.getPrepaidTotal() + "đ)");
        }

        LocalDateTime now = nowVn();
        String before = toJsonSafe(summarizeBooking(booking));

        if (refundAmount.compareTo(BigDecimal.ZERO) > 0) {
            Payment refPay = new Payment();
            refPay.setBooking(booking);
            refPay.setPaymentType(PaymentType.CHARGING_REFUND);
            refPay.setMethod(PaymentMethod.E_WALLET);
            refPay.setAmount(refundAmount);
            refPay.setPaymentDate(now);
            refPay.setRefundDate(now);
            refPay.setStatus(refundAmount.compareTo(nvl(booking.getDepositAmount())) >= 0
                    ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
            refPay.setTransactionRef("DEMO-ADM-REF-" + bookingId + "-" + (System.currentTimeMillis() % 10000));
            refPay.setNotes("Admin duyệt hoàn cọc ngoại lệ: " + reason.trim());
            refPay.setIsDemoTransaction(Boolean.TRUE);
            refPay.setCreatedByUserId(adminId);
            refPay.setUpdatedAt(now);
            paymentRepository.save(refPay);

            booking.setRefundAmount(nvl(booking.getRefundAmount()).add(refundAmount));
            booking.setPaymentStatus(booking.getRefundAmount().compareTo(nvl(booking.getPrepaidTotal())) >= 0
                    ? ChargingPaymentStatus.REFUNDED
                    : ChargingPaymentStatus.PARTIALLY_REFUNDED);
        }

        if (booking.getSessionStatus() == ChargingSessionStatus.PENDING_VERIFICATION) {
            booking.setSessionStatus(ChargingSessionStatus.COMPLETED);
        }
        booking.setUpdatedAt(now);
        Booking saved = bookingRepository.save(booking);

        recordAudit("DEPOSIT", bookingId, "ADMIN_EXCEPTION_REFUND", adminId, "ADMIN", "ADMIN_EXCEPTION",
                reason.trim() + " (Hoàn: " + refundAmount + "đ)", before, toJsonSafe(summarizeBooking(saved)));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("booking", saved);
        resp.put("approvedRefundAmount", refundAmount);
        resp.put("reason", reason.trim());
        return resp;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChargingAuditLog> getAuditLogs(String entityType, Integer entityId) {
        if (entityType != null && !entityType.isBlank() && entityId != null) {
            return auditRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(entityType.trim().toUpperCase(), entityId);
        }
        return auditRepository.findTop100ByOrderByCreatedAtDesc();
    }

    // ==================== HELPERS ====================

    private Contract requireValidActiveContract(Integer userId, Integer contractId) {
        List<Contract> userContracts = contractRepository.findByUserUserId(userId);
        if (contractId != null) {
            Contract match = userContracts.stream()
                    .filter(c -> contractId.equals(c.getContractId()))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                            "Hợp đồng thuê xe #" + contractId + " không thuộc tài khoản của bạn"));
            if (match.getStatus() != ContractStatus.ACTIVE) {
                throw new IllegalStateException("Hợp đồng thuê xe #" + contractId + " không còn hiệu lực (trạng thái: " + match.getStatus() + "). Bạn chỉ được đăng ký trạm sạc cho xe thuộc hợp đồng đang thuê (ACTIVE).");
            }
            if (match.getVehicle() == null) {
                throw new IllegalStateException("Hợp đồng #" + contractId + " chưa gắn với xe hợp lệ");
            }
            return match;
        }
        return userContracts.stream()
                .filter(c -> c.getStatus() == ContractStatus.ACTIVE && c.getVehicle() != null)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Bạn hiện không có hợp đồng thuê xe nào đang có hiệu lực (ACTIVE) để đăng ký sử dụng trạm sạc."));
    }

    private List<Booking> findCustomerActiveBookings(Integer userId, LocalDateTime now) {
        return bookingRepository.findByUserUserIdAndBookingStatusIn(userId, ACTIVE_SLOT_STATUSES).stream()
                .filter(b -> b.getBookingStatus() != BookingStatus.PENDING_PAYMENT
                        || (b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isAfter(now)))
                .toList();
    }

    private void releasePortAfterSession(ChargingPort port, Integer completedBookingId, LocalDateTime now) {
        if (port == null || UNAVAILABLE_PORT_STATUSES.contains(port.getStatus())) return;
        ChargingPortStatus oldStatus = port.getStatus();
        List<Booking> imminent = bookingRepository
                .findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(port.getPortId(), List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN))
                .stream()
                .filter(b -> !b.getBookingId().equals(completedBookingId))
                .filter(b -> b.getStartTime() != null && !b.getStartTime().isAfter(now.plusMinutes(30)))
                .toList();
        ChargingPortStatus nextStatus = imminent.isEmpty() ? ChargingPortStatus.AVAILABLE : ChargingPortStatus.RESERVED;
        port.setStatus(nextStatus);
        port.setUpdatedAt(now);
        chargingPortRepository.save(port);
        chargingPortService.syncStationSlotCounts(port.getStation().getStationId());
        if (oldStatus != nextStatus) {
            recordAudit("PORT", port.getPortId(), "PORT_RELEASED", null, "SYSTEM", "SESSION_LIFECYCLE",
                    "Cập nhật trạng thái trụ sau khi kết thúc/hủy booking #" + completedBookingId,
                    oldStatus.name(), nextStatus.name());
        }
    }

    private void updateHeldDepositPaymentStatus(Integer bookingId, PaymentStatus newStatus, LocalDateTime now) {
        List<Payment> list = paymentRepository.findByBookingBookingId(bookingId);
        for (Payment p : list) {
            if (p.getPaymentType() == PaymentType.CHARGING_DEPOSIT && p.getStatus() == PaymentStatus.HELD) {
                p.setStatus(newStatus);
                if (newStatus == PaymentStatus.REFUNDED || newStatus == PaymentStatus.PARTIALLY_REFUNDED) {
                    p.setRefundDate(now);
                }
                p.setUpdatedAt(now);
                paymentRepository.save(p);
            }
        }
    }

    private void validateOperatingHours(Station station, LocalDateTime startTime, LocalDateTime endTime) {
        if (station == null) return;
        String hours = station.getOperatingHours();
        if (hours == null || hours.isBlank() || hours.contains("24/7")) return;
        String[] parts = hours.split("-");
        if (parts.length != 2) return;
        try {
            LocalTime open = LocalTime.parse(parts[0].trim());
            LocalTime close = LocalTime.parse(parts[1].trim());
            if (!startTime.toLocalDate().equals(endTime.toLocalDate())
                    || startTime.toLocalTime().isBefore(open)
                    || endTime.toLocalTime().isAfter(close)) {
                throw new IllegalArgumentException("Khung giờ đăng ký sạc phải nằm trong giờ hoạt động của trạm (" + hours + ")");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ignored) {
            // Non-standard hours format
        }
    }

    private BigDecimal resolveBatteryCapacity(Model model) {
        if (model != null && model.getBatteryCapacityKwh() != null && model.getBatteryCapacityKwh().compareTo(BigDecimal.ZERO) > 0) {
            return model.getBatteryCapacityKwh();
        }
        return new BigDecimal("60.00");
    }

    private List<String> resolveSupportedConnectors(Model model) {
        if (model == null || model.getSupportedConnectorTypes() == null || model.getSupportedConnectorTypes().isBlank()) {
            return List.of("TYPE_2", "CCS2");
        }
        return Arrays.stream(model.getSupportedConnectorTypes().split(","))
                .map(s -> s.trim().toUpperCase())
                .filter(s -> !s.isBlank())
                .collect(Collectors.toList());
    }

    private BigDecimal resolveMaxAcPower(Model model) {
        if (model != null && model.getMaxAcPowerKw() != null) return model.getMaxAcPowerKw();
        return new BigDecimal("11.00");
    }

    private BigDecimal resolveMaxDcPower(Model model) {
        if (model != null && model.getMaxDcPowerKw() != null) return model.getMaxDcPowerKw();
        return new BigDecimal("60.00");
    }

    private BigDecimal resolvePortLateFee(ChargingPort port, ChargingPolicyConfig policy) {
        if (port.getLateArrivalFeePerMinute() != null) return port.getLateArrivalFeePerMinute();
        return policy.getDefaultLateArrivalFeePerMinute();
    }

    private int resolvePortGraceMinutes(ChargingPort port, ChargingPolicyConfig policy) {
        if (port.getOvertimeGraceMinutes() != null) return port.getOvertimeGraceMinutes();
        return policy.getDefaultOvertimeGraceMinutes();
    }

    private Booking getBookingOrThrow(Integer bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đăng ký trạm sạc #" + bookingId));
    }

    private void assertOwnerOrAdmin(Booking booking, Integer userId) {
        if (userId == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập");
        if (booking.getUser() != null && booking.getUser().getUserId().equals(userId)) return;
        User actor = userService.getUserById(userId);
        if (actor.getRole() != UserRole.ADMIN && actor.getRole() != UserRole.STAFF) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền thao tác trên đăng ký của khách hàng khác");
        }
    }

    private Map<String, Object> summarizeBooking(Booking b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bookingId", b.getBookingId());
        m.put("registrationCode", b.getRegistrationCode());
        m.put("bookingStatus", b.getBookingStatus() != null ? b.getBookingStatus().name() : null);
        m.put("sessionStatus", b.getSessionStatus() != null ? b.getSessionStatus().name() : null);
        m.put("paymentStatus", b.getPaymentStatus() != null ? b.getPaymentStatus().name() : null);
        m.put("slotFee", b.getSlotFee());
        m.put("estimatedEnergyFee", b.getEstimatedEnergyFee());
        m.put("actualEnergyFee", b.getActualEnergyFee());
        m.put("depositAmount", b.getDepositAmount());
        m.put("lateArrivalDeduction", b.getLateArrivalDeduction());
        m.put("idleFee", b.getIdleFee());
        m.put("refundAmount", b.getRefundAmount());
        m.put("additionalDueAmount", b.getAdditionalDueAmount());
        return m;
    }

    private void recordAudit(String entityType, Integer entityId, String action, Integer actorUserId, String actorRole,
                             String dataSource, String reason, String beforeSnapshot, String afterSnapshot) {
        try {
            ChargingAuditLog logRow = new ChargingAuditLog();
            logRow.setEntityType(entityType);
            logRow.setEntityId(entityId != null ? entityId : 0);
            logRow.setAction(action);
            logRow.setActorUserId(actorUserId);
            logRow.setActorRole(actorRole);
            logRow.setDataSource(dataSource);
            logRow.setReason(reason);
            logRow.setBeforeSnapshot(beforeSnapshot);
            logRow.setAfterSnapshot(afterSnapshot);
            LocalDateTime now = nowVn();
            logRow.setCreatedAt(now);
            logRow.setUpdatedAt(now);
            auditRepository.save(logRow);
        } catch (Exception ex) {
            log.warn("Could not write ChargingAuditLog: {}", ex.getMessage());
        }
    }

    private String buildCancellationPolicyText(ChargingPolicyConfig p) {
        int pct = p.getPartialRefundRate().multiply(new BigDecimal("100")).intValue();
        return String.format(
                "Hủy trước %d phút: hoàn 100%% tiền cọc & phí trả trước. Hủy trước %d–%d phút: hoàn %d%% tiền cọc & tiền điện dự kiến. Hủy sát giờ (<%d phút): không hoàn tiền cọc. Không đến sau %d phút: tính No-show, khấu trừ 100%% tiền cọc và ghi nhận 1 lần vi phạm (lần %d tạm khóa quyền đăng ký trạm sạc).",
                p.getFullRefundBeforeMinutes(),
                p.getPartialRefundBeforeMinutes(), p.getFullRefundBeforeMinutes(), pct,
                p.getPartialRefundBeforeMinutes(),
                p.getNoShowGraceMinutes(),
                p.getViolationSuspensionThreshold()
        );
    }

    private BigDecimal nvl(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private String asString(Object o) {
        return o == null ? null : o.toString();
    }

    private BigDecimal toDecimal(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal bd) return bd;
        String s = o.toString().trim();
        if (s.isEmpty()) return null;
        return new BigDecimal(s);
    }

    private int toInt(Object o, int fallback) {
        Integer v = toIntObj(o);
        return v != null ? v : fallback;
    }

    private Integer toIntObj(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        String s = o.toString().trim();
        if (s.isEmpty()) return null;
        return Integer.parseInt(s);
    }

    private PaymentMethod parsePaymentMethod(String raw) {
        if (raw == null || raw.isBlank()) return PaymentMethod.E_WALLET;
        try {
            return PaymentMethod.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return PaymentMethod.E_WALLET;
        }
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

    private LocalDateTime parseOptionalDateTime(Object raw, LocalDateTime fallback) {
        if (raw == null) return fallback;
        String s = raw.toString().trim();
        if (s.isEmpty()) return fallback;
        return parseDateTime(s);
    }

    private String toJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }

    private String toJsonListSafe(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s.isBlank() ? null : s;
        return toJsonSafe(obj);
    }
}
