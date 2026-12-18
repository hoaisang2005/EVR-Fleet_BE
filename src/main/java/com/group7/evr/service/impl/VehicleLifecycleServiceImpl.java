package com.group7.evr.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.ContractService;
import com.group7.evr.service.UserService;
import com.group7.evr.service.VehicleLifecycleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class VehicleLifecycleServiceImpl implements VehicleLifecycleService {

    private static final Set<String> ALLOWED_MEDIA_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".webp", ".mp4", ".webm", ".mov", ".ogg"
    );
    private static final long MAX_MEDIA_FILE_BYTES = 25L * 1024L * 1024L; // 25MB (supports short inspection videos)
    private static final int UPCOMING_MAINTENANCE_DAYS = 14;
    private static final BigDecimal UPCOMING_MAINTENANCE_KM = new BigDecimal("500");

    private final VehicleRepository vehicleRepository;
    private final ContractRepository contractRepository;
    private final UserRepository userRepository;
    private final VehicleConditionReportRepository reportRepository;
    private final VehicleDamageRepository damageRepository;
    private final VehicleCleaningLogRepository cleaningLogRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final PaymentRepository paymentRepository;
    private final StationRepository stationRepository;
    private final VehicleDispatchLogRepository dispatchLogRepository;
    private final ContractService contractService;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    private final Path lifecycleUploadDir = Paths.get("uploads", "lifecycle");

    @Override
    public List<String> uploadMedia(MultipartFile[] files) throws IOException {
        if (files == null || files.length == 0) {
            return Collections.emptyList();
        }
        Files.createDirectories(lifecycleUploadDir);
        List<String> urls = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) continue;
            if (file.getSize() > MAX_MEDIA_FILE_BYTES) {
                throw new IllegalArgumentException("Tệp vượt quá dung lượng tối đa 25MB: " + file.getOriginalFilename());
            }
            String original = StringUtils.cleanPath(Objects.requireNonNullElse(file.getOriginalFilename(), "media.jpg"));
            String ext = ".jpg";
            int dot = original.lastIndexOf('.');
            if (dot >= 0 && dot < original.length() - 1) {
                String candidate = original.substring(dot).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]", "");
                if (ALLOWED_MEDIA_EXTENSIONS.contains(candidate)) {
                    ext = candidate;
                } else {
                    throw new IllegalArgumentException("Định dạng tệp không được hỗ trợ: " + candidate + " (chỉ hỗ trợ ảnh JPG/PNG/WEBP và video MP4/WEBM/MOV).");
                }
            }
            String fileName = UUID.randomUUID() + ext;
            Path target = lifecycleUploadDir.resolve(fileName);
            Files.write(target, file.getBytes());
            urls.add("/uploads/lifecycle/" + fileName);
        }
        return urls;
    }

    @Override
    public List<Map<String, Object>> listVehiclesLifecycle(Integer actorUserId, Integer stationId) {
        User actor = resolveActor(actorUserId);
        List<Vehicle> vehicles;
        if (actor != null && UserRole.STAFF.equals(actor.getRole()) && actor.getStation() != null) {
            vehicles = vehicleRepository.findByStationStationId(actor.getStation().getStationId());
        } else if (stationId != null) {
            vehicles = vehicleRepository.findByStationStationId(stationId);
        } else {
            vehicles = vehicleRepository.findAll();
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Vehicle v : vehicles) {
            List<VehicleDamage> allDamages = damageRepository.findByVehicleVehicleIdOrderByDetectedAtDesc(v.getVehicleId());
            List<VehicleDamage> activeDamages = allDamages.stream()
                    .filter(d -> !DamageStatus.RESOLVED.equals(d.getStatus()))
                    .toList();
            boolean hasUnsafeDamage = activeDamages.stream().anyMatch(d -> Boolean.TRUE.equals(d.getAffectsSafety()));
            List<VehicleCleaningLog> cleanings = cleaningLogRepository.findByVehicleVehicleIdOrderByCleanedAtDesc(v.getVehicleId());
            List<VehicleConditionReport> reports = reportRepository.findByVehicleVehicleIdOrderByReportTimeDesc(v.getVehicleId());

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("vehicle", v);
            item.put("operationalStatus", v.getStatus() != null ? v.getStatus().name() : VehicleStatus.AVAILABLE.name());
            item.put("damageStatus", resolveEffectiveDamageStatus(allDamages).name());
            item.put("activeDamageCount", activeDamages.size());
            item.put("totalDamageHistoryCount", allDamages.size());
            item.put("hasUnsafeDamage", hasUnsafeDamage);
            item.put("canRent", VehicleStatus.AVAILABLE.equals(v.getStatus()) && !hasUnsafeDamage);
            item.put("requiresPostReturnInspection", Boolean.TRUE.equals(v.getRequiresPostReturnInspection()));
            item.put("requiresCleaning", Boolean.TRUE.equals(v.getRequiresCleaning()));
            item.put("galleryMedia", parseStringList(v.getGalleryMedia()));
            item.put("maintenanceDueStatus", computeMaintenanceDueStatus(v));
            item.put("latestCleaning", cleanings.isEmpty() ? null : summarizeCleaning(cleanings.get(0)));
            item.put("latestInspection", reports.isEmpty() ? null : summarizeReport(reports.get(0)));
            item.put("activeDamages", activeDamages.stream().map(this::toDamageDto).toList());
            result.add(item);
        }
        return result;
    }

    @Override
    @Transactional
    public Vehicle updateVehicleBaseline(Integer vehicleId, Integer actorUserId, Map<String, Object> payload) {
        Vehicle vehicle = getVehicleOrThrow(vehicleId);
        User actor = resolveActor(actorUserId);
        assertStationPermission(actor, vehicle);

        if (payload.containsKey("overallConditionNotes")) {
            vehicle.setOverallConditionNotes(asString(payload.get("overallConditionNotes")));
        }
        if (payload.containsKey("galleryMedia")) {
            vehicle.setGalleryMedia(toJsonArray(payload.get("galleryMedia")));
        }
        if (payload.containsKey("mileage") && payload.get("mileage") != null && !payload.get("mileage").toString().isBlank()) {
            BigDecimal km = new BigDecimal(payload.get("mileage").toString());
            if (km.compareTo(BigDecimal.ZERO) < 0) throw new IllegalArgumentException("Số km không hợp lệ");
            vehicle.setMileage(km);
        }
        if (payload.containsKey("batteryLevel") && payload.get("batteryLevel") != null && !payload.get("batteryLevel").toString().isBlank()) {
            BigDecimal battery = new BigDecimal(payload.get("batteryLevel").toString());
            if (battery.compareTo(BigDecimal.ZERO) < 0 || battery.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Mức pin phải nằm trong khoảng 0 - 100%");
            }
            vehicle.setBatteryLevel(battery);
        }
        if (payload.containsKey("operationalStatus") && StringUtils.hasText(asString(payload.get("operationalStatus")))) {
            VehicleStatus requested = parseVehicleStatus(asString(payload.get("operationalStatus")));
            if (VehicleStatus.AVAILABLE.equals(requested)) {
                boolean hasUnsafe = hasUnsafeActiveDamage(vehicleId);
                if (hasUnsafe) {
                    throw new IllegalStateException("Không thể chuyển xe sang Sẵn sàng cho thuê khi còn hư hỏng ảnh hưởng đến an toàn.");
                }
            }
            vehicle.setStatus(requested);
        }

        Vehicle saved = vehicleRepository.save(vehicle);
        if (actor != null) {
            userService.logAudit(actor, "Updated baseline condition for vehicle " + vehicle.getPlateNumber());
        }
        return saved;
    }

    @Override
    @Transactional
    public VehicleConditionReport recordHandoverInspection(Integer contractId, Integer staffId, Map<String, Object> payload) {
        Contract contract = contractRepository.findById(contractId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + contractId));
        User staff = requireActor(staffId);
        Vehicle vehicle = contract.getVehicle();
        if (vehicle == null) throw new IllegalArgumentException("Hợp đồng không có thông tin xe");
        assertStationPermission(staff, vehicle);

        if (contract.getStartTime() != null && LocalDateTime.now().isBefore(contract.getStartTime())) {
            java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
            throw new IllegalStateException(
                    "Chưa đến thời gian nhận xe theo hợp đồng (bắt đầu lúc "
                            + contract.getStartTime().format(fmt)
                            + "). Nhân viên không được bàn giao xe trước giờ hẹn.");
        }

        if (hasUnsafeActiveDamage(vehicle.getVehicleId())) {
            throw new IllegalStateException("Xe đang có lỗi nghiêm trọng ảnh hưởng an toàn — không thể bàn giao cho khách.");
        }

        BigDecimal battery = parseDecimal(payload.get("battery"), vehicle.getBatteryLevel());
        BigDecimal mileage = parseDecimal(payload.get("mileage"), vehicle.getMileage());
        if (battery != null && (battery.compareTo(BigDecimal.ZERO) < 0 || battery.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalArgumentException("Mức pin phải từ 0 đến 100%");
        }

        // Snapshot all currently active pre-existing damages on this vehicle (do NOT duplicate them!)
        List<VehicleDamage> existingActive = damageRepository
                .findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(vehicle.getVehicleId(), DamageStatus.RESOLVED);
        List<Map<String, Object>> snapshot = existingActive.stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("damageId", d.getDamageId());
            m.put("damageCode", d.getDamageCode());
            m.put("location", d.getLocation());
            m.put("severity", d.getSeverity() != null ? d.getSeverity().name() : null);
            m.put("description", d.getDescription());
            return m;
        }).toList();

        VehicleConditionReport report = new VehicleConditionReport();
        report.setContract(contract);
        report.setVehicle(vehicle);
        report.setStaff(staff);
        report.setReportType(ReportType.PRE_RENTAL);
        report.setReportTime(LocalDateTime.now());
        report.setBattery(battery);
        report.setMileage(mileage);
        report.setExteriorNotes(asString(payload.get("exteriorNotes")));
        report.setInteriorNotes(asString(payload.get("interiorNotes")));
        report.setCriticalPartsNotes(asString(payload.get("criticalPartsNotes")));
        report.setDamageDescription(asString(payload.get("damageDescription")));
        report.setPhotos(toJsonArray(payload.get("photos")));
        report.setVideos(toJsonArray(payload.get("videos")));
        report.setExistingDamageSnapshot(writeJsonSafe(snapshot));
        report.setEvidenceStatus("CONFIRMED");

        if (battery != null) vehicle.setBatteryLevel(battery);
        if (mileage != null) vehicle.setMileage(mileage);
        vehicleRepository.save(vehicle);

        VehicleConditionReport saved = reportRepository.save(report);
        userService.logAudit(staff, "Recorded PRE_RENTAL handover inspection for contract " + contractId
                + " (snapshot " + existingActive.size() + " existing damages)");
        return saved;
    }

    @Override
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> recordReturnInspectionAndProcess(Integer contractId, Integer staffId, Map<String, Object> payload) {
        Contract contract = contractRepository.findById(contractId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + contractId));
        User staff = requireActor(staffId);
        Vehicle vehicle = contract.getVehicle();
        if (vehicle == null) throw new IllegalArgumentException("Hợp đồng không có thông tin xe");
        assertStationPermission(staff, vehicle);

        BigDecimal battery = parseDecimal(payload.get("battery"), vehicle.getBatteryLevel());
        BigDecimal mileage = parseDecimal(payload.get("mileage"), vehicle.getMileage());
        if (battery != null && (battery.compareTo(BigDecimal.ZERO) < 0 || battery.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalArgumentException("Mức pin phải từ 0 đến 100%");
        }

        // Complete the rental contract if still ACTIVE (settles rental fee + refunds held deposit)
        if (ContractStatus.ACTIVE.equals(contract.getStatus())) {
            contract = contractService.returnVehicle(
                    contractId,
                    staff,
                    staff,
                    battery != null ? battery.doubleValue() : null
            );
            vehicle = getVehicleOrThrow(vehicle.getVehicleId());
        }

        // Snapshot pre-existing active damages BEFORE adding any new return damages
        List<VehicleDamage> preExistingBeforeReturn = damageRepository
                .findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(vehicle.getVehicleId(), DamageStatus.RESOLVED);
        List<String> existingCodes = preExistingBeforeReturn.stream()
                .map(VehicleDamage::getDamageCode)
                .filter(Objects::nonNull)
                .toList();

        String evidenceStatus = StringUtils.hasText(asString(payload.get("evidenceStatus")))
                ? asString(payload.get("evidenceStatus")).trim().toUpperCase(Locale.ROOT)
                : "CONFIRMED";

        VehicleConditionReport report = new VehicleConditionReport();
        report.setContract(contract);
        report.setVehicle(vehicle);
        report.setStaff(staff);
        report.setReportType(ReportType.POST_RENTAL);
        report.setReportTime(LocalDateTime.now());
        report.setBattery(battery);
        report.setMileage(mileage);
        report.setExteriorNotes(asString(payload.get("exteriorNotes")));
        report.setInteriorNotes(asString(payload.get("interiorNotes")));
        report.setCriticalPartsNotes(asString(payload.get("criticalPartsNotes")));
        report.setDamageDescription(asString(payload.get("damageDescription")));
        report.setPhotos(toJsonArray(payload.get("photos")));
        report.setVideos(toJsonArray(payload.get("videos")));
        report.setExistingDamageSnapshot(writeJsonSafe(existingCodes));
        report.setEvidenceStatus(evidenceStatus);
        report = reportRepository.save(report);

        // Create any NEW damages discovered during return (never duplicating old ones!)
        List<VehicleDamage> createdDamages = new ArrayList<>();
        Object rawNewDamages = payload.get("newDamages");
        if (rawNewDamages instanceof List<?> list) {
            for (Object obj : list) {
                if (obj instanceof Map<?, ?> rawMap) {
                    Map<String, Object> dmgPayload = new HashMap<>();
                    rawMap.forEach((k, v) -> dmgPayload.put(String.valueOf(k), v));
                    dmgPayload.put("contractId", contract.getContractId());
                    if (contract.getUser() != null) {
                        dmgPayload.put("customerId", contract.getUser().getUserId());
                    }
                    dmgPayload.put("inspectionReportId", report.getReportId());
                    if (!dmgPayload.containsKey("originType")) {
                        boolean pendingVerify = "PENDING_VERIFICATION".equals(evidenceStatus)
                                || Boolean.TRUE.equals(dmgPayload.get("pendingVerification"));
                        dmgPayload.put("originType", pendingVerify
                                ? DamageOriginType.PENDING_VERIFICATION.name()
                                : DamageOriginType.NEW_ON_RETURN.name());
                    }
                    createdDamages.add(createDamageInternal(vehicle, staff, dmgPayload));
                }
            }
        }

        if (battery != null) vehicle.setBatteryLevel(battery);
        if (mileage != null) vehicle.setMileage(mileage);
        vehicle.setRequiresPostReturnInspection(Boolean.FALSE);
        // Rule #2: Every return MUST be cleaned before becoming AVAILABLE again (NO auto-maintenance!)
        vehicle.setRequiresCleaning(Boolean.TRUE);

        if (hasUnsafeActiveDamage(vehicle.getVehicleId())) {
            vehicle.setStatus(VehicleStatus.TEMPORARILY_UNAVAILABLE);
        } else {
            vehicle.setStatus(VehicleStatus.CLEANING);
        }
        syncVehicleDamageStatus(vehicle);
        vehicle = vehicleRepository.save(vehicle);

        userService.logAudit(staff, "Completed POST_RENTAL return inspection for contract " + contractId
                + " (newDamages=" + createdDamages.size() + ", vehicleStatus=" + vehicle.getStatus() + ")");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contract", contract);
        result.put("vehicle", vehicle);
        result.put("report", summarizeReport(report));
        result.put("preExistingDamages", preExistingBeforeReturn.stream().map(this::toDamageDto).toList());
        result.put("newDamages", createdDamages.stream().map(this::toDamageDto).toList());
        result.put("nextRequiredStep", "CLEANING");
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> recordCleaning(Integer vehicleId, Integer staffId, Map<String, Object> payload) {
        Vehicle vehicle = getVehicleOrThrow(vehicleId);
        User staff = requireActor(staffId);
        assertStationPermission(staff, vehicle);

        VehicleCleaningLog logEntry = new VehicleCleaningLog();
        logEntry.setVehicle(vehicle);
        logEntry.setStaff(staff);
        if (payload.get("contractId") != null && !payload.get("contractId").toString().isBlank()) {
            Integer cid = Integer.valueOf(payload.get("contractId").toString());
            contractRepository.findById(cid).ifPresent(logEntry::setContract);
        }
        logEntry.setCleanedExterior(asBoolean(payload.get("cleanedExterior"), true));
        logEntry.setCleanedInterior(asBoolean(payload.get("cleanedInterior"), true));
        logEntry.setVacuumed(asBoolean(payload.get("vacuumed"), true));
        logEntry.setWipedSeatsAndDashboard(asBoolean(payload.get("wipedSeatsAndDashboard"), true));
        logEntry.setCleanedTrunk(asBoolean(payload.get("cleanedTrunk"), true));
        logEntry.setCheckedAccessories(asBoolean(payload.get("checkedAccessories"), true));
        logEntry.setNotes(asString(payload.get("notes")));
        logEntry.setPhotos(toJsonArray(payload.get("photos")));
        String status = StringUtils.hasText(asString(payload.get("status")))
                ? asString(payload.get("status")).trim().toUpperCase(Locale.ROOT)
                : "COMPLETED";
        logEntry.setStatus(status);
        logEntry.setCleanedAt(LocalDateTime.now());

        VehicleCleaningLog savedLog = cleaningLogRepository.save(logEntry);

        if ("COMPLETED".equals(status)) {
            vehicle.setRequiresCleaning(Boolean.FALSE);
            vehicle.setRequiresPostReturnInspection(Boolean.FALSE);
            if (hasUnsafeActiveDamage(vehicleId)) {
                vehicle.setStatus(VehicleStatus.TEMPORARILY_UNAVAILABLE);
            } else if (hasInProgressMaintenance(vehicleId)) {
                vehicle.setStatus(VehicleStatus.MAINTENANCE);
            } else if (hasUnderRepairDamage(vehicleId) && VehicleStatus.REPAIRING.equals(vehicle.getStatus())) {
                vehicle.setStatus(VehicleStatus.REPAIRING);
            } else if (!VehicleStatus.RENTED.equals(vehicle.getStatus())
                    && !VehicleStatus.OUT_OF_SERVICE.equals(vehicle.getStatus())) {
                // Rule #7 / VII: Minor cosmetic damage does NOT block returning to AVAILABLE!
                vehicle.setStatus(VehicleStatus.AVAILABLE);
            }
        } else {
            vehicle.setStatus(VehicleStatus.CLEANING);
        }
        vehicle = vehicleRepository.save(vehicle);

        userService.logAudit(staff, "Recorded cleaning (" + status + ") for vehicle " + vehicle.getPlateNumber());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("cleaningLog", summarizeCleaning(savedLog));
        response.put("vehicle", vehicle);
        response.put("operationalStatus", vehicle.getStatus().name());
        return response;
    }

    @Override
    @Transactional
    public VehicleDamage createDamage(Integer vehicleId, Integer actorUserId, Map<String, Object> payload) {
        Vehicle vehicle = getVehicleOrThrow(vehicleId);
        User actor = requireActor(actorUserId);
        assertStationPermission(actor, vehicle);
        VehicleDamage saved = createDamageInternal(vehicle, actor, payload);
        syncVehicleDamageStatus(vehicle);
        if (Boolean.TRUE.equals(saved.getAffectsSafety()) && !VehicleStatus.RENTED.equals(vehicle.getStatus())) {
            vehicle.setStatus(VehicleStatus.TEMPORARILY_UNAVAILABLE);
        }
        vehicleRepository.save(vehicle);
        return saved;
    }

    private VehicleDamage createDamageInternal(Vehicle vehicle, User actor, Map<String, Object> payload) {
        String location = asString(payload.get("location"));
        String description = asString(payload.get("description"));
        if (!StringUtils.hasText(location) || !StringUtils.hasText(description)) {
            throw new IllegalArgumentException("Vui lòng nhập đầy đủ vị trí hư hỏng và mô tả lỗi.");
        }

        DamageOriginType origin = parseEnum(DamageOriginType.class, asString(payload.get("originType")), DamageOriginType.PRE_EXISTING);
        DamageSeverity severity = parseEnum(DamageSeverity.class, asString(payload.get("severity")), DamageSeverity.LOW);
        boolean affectsSafety = asBoolean(payload.get("affectsSafety"),
                DamageSeverity.CRITICAL.equals(severity));

        DamageStatus initialStatus;
        if (payload.get("status") != null && StringUtils.hasText(payload.get("status").toString())) {
            initialStatus = parseEnum(DamageStatus.class, payload.get("status").toString(), DamageStatus.NEWLY_RECORDED);
        } else if (DamageOriginType.PENDING_VERIFICATION.equals(origin)) {
            initialStatus = DamageStatus.PENDING_VERIFICATION;
        } else {
            initialStatus = DamageStatus.NEWLY_RECORDED;
        }

        VehicleDamage dmg = new VehicleDamage();
        dmg.setVehicle(vehicle);
        dmg.setRecordedBy(actor);
        dmg.setUpdatedBy(actor);
        dmg.setOriginType(origin);
        dmg.setLocation(location.trim());
        dmg.setDescription(description.trim());
        dmg.setSeverity(severity);
        dmg.setAffectsSafety(affectsSafety);
        dmg.setStatus(initialStatus);

        // Rule #11: NEVER automatically conclude customer responsibility when evidence is pending verification!
        if (DamageStatus.PENDING_VERIFICATION.equals(initialStatus)
                || DamageOriginType.PENDING_VERIFICATION.equals(origin)) {
            dmg.setCustomerResponsible(null);
        } else if (payload.containsKey("customerResponsible") && payload.get("customerResponsible") != null
                && !payload.get("customerResponsible").toString().isBlank()) {
            dmg.setCustomerResponsible(Boolean.valueOf(payload.get("customerResponsible").toString()));
        } else {
            dmg.setCustomerResponsible(null);
        }

        dmg.setDetectedAt(LocalDateTime.now());
        dmg.setUpdatedAt(LocalDateTime.now());
        dmg.setBeforePhotos(toJsonArray(payload.get("beforePhotos")));
        dmg.setBeforeVideos(toJsonArray(payload.get("beforeVideos")));
        dmg.setNotes(asString(payload.get("notes")));

        if (payload.get("contractId") != null && !payload.get("contractId").toString().isBlank()) {
            Integer cid = Integer.valueOf(payload.get("contractId").toString());
            contractRepository.findById(cid).ifPresent(c -> {
                dmg.setContract(c);
                if (dmg.getCustomer() == null && c.getUser() != null) {
                    dmg.setCustomer(c.getUser());
                }
            });
        }
        if (payload.get("customerId") != null && !payload.get("customerId").toString().isBlank()) {
            Integer uid = Integer.valueOf(payload.get("customerId").toString());
            userRepository.findById(uid).ifPresent(dmg::setCustomer);
        }
        if (payload.get("inspectionReportId") != null && !payload.get("inspectionReportId").toString().isBlank()) {
            Integer rid = Integer.valueOf(payload.get("inspectionReportId").toString());
            reportRepository.findById(rid).ifPresent(dmg::setInspectionReport);
        }

        VehicleDamage saved = damageRepository.save(dmg);
        if (!StringUtils.hasText(saved.getDamageCode())) {
            saved.setDamageCode(String.format("DMG-%05d", saved.getDamageId()));
            saved = damageRepository.save(saved);
        }
        userService.logAudit(actor, "Recorded vehicle damage " + saved.getDamageCode()
                + " on " + vehicle.getPlateNumber() + " (" + severity + ", safety=" + affectsSafety + ")");
        return saved;
    }

    @Override
    @Transactional
    public VehicleDamage updateDamagePlan(Integer damageId, Integer actorUserId, Map<String, Object> payload) {
        VehicleDamage dmg = getDamageOrThrow(damageId);
        User actor = requireActor(actorUserId);
        assertStationPermission(actor, dmg.getVehicle());

        if (payload.containsKey("severity") && StringUtils.hasText(asString(payload.get("severity")))) {
            dmg.setSeverity(parseEnum(DamageSeverity.class, asString(payload.get("severity")), dmg.getSeverity()));
        }
        if (payload.containsKey("affectsSafety") && payload.get("affectsSafety") != null) {
            dmg.setAffectsSafety(asBoolean(payload.get("affectsSafety"), Boolean.TRUE.equals(dmg.getAffectsSafety())));
        }
        if (payload.containsKey("repairPlan")) {
            dmg.setRepairPlan(asString(payload.get("repairPlan")));
        }
        if (payload.containsKey("estimatedRepairCost")) {
            dmg.setEstimatedRepairCost(parseDecimal(payload.get("estimatedRepairCost"), dmg.getEstimatedRepairCost()));
        }
        if (payload.containsKey("estimatedCompletionDate")) {
            dmg.setEstimatedCompletionDate(parseDateTime(asString(payload.get("estimatedCompletionDate"))));
        }
        if (payload.containsKey("notes")) {
            dmg.setNotes(asString(payload.get("notes")));
        }
        if (payload.containsKey("customerResponsible")) {
            Object cr = payload.get("customerResponsible");
            dmg.setCustomerResponsible(cr == null || cr.toString().isBlank() ? null : Boolean.valueOf(cr.toString()));
        }
        if (payload.containsKey("status") && StringUtils.hasText(asString(payload.get("status")))) {
            DamageStatus nextStatus = parseEnum(DamageStatus.class, asString(payload.get("status")), dmg.getStatus());
            if (DamageStatus.RESOLVED.equals(nextStatus) && dmg.getRepairCompletedAt() == null) {
                dmg.setRepairCompletedAt(LocalDateTime.now());
            }
            dmg.setStatus(nextStatus);
        } else if (DamageStatus.NEWLY_RECORDED.equals(dmg.getStatus())) {
            dmg.setStatus(DamageStatus.PENDING_ACTION);
        }
        dmg.setUpdatedBy(actor);
        dmg.setUpdatedAt(LocalDateTime.now());

        VehicleDamage saved = damageRepository.save(dmg);
        Vehicle vehicle = dmg.getVehicle();
        syncVehicleDamageStatus(vehicle);
        if (Boolean.TRUE.equals(saved.getAffectsSafety())
                && !DamageStatus.RESOLVED.equals(saved.getStatus())
                && !VehicleStatus.RENTED.equals(vehicle.getStatus())
                && !VehicleStatus.REPAIRING.equals(vehicle.getStatus())) {
            vehicle.setStatus(VehicleStatus.TEMPORARILY_UNAVAILABLE);
        }
        vehicleRepository.save(vehicle);

        userService.logAudit(actor, "Updated damage plan for " + saved.getDamageCode() + " -> " + saved.getStatus());
        return saved;
    }

    @Override
    @Transactional
    public VehicleDamage startDamageRepair(Integer damageId, Integer actorUserId, Map<String, Object> payload) {
        VehicleDamage dmg = getDamageOrThrow(damageId);
        User actor = requireActor(actorUserId);
        assertStationPermission(actor, dmg.getVehicle());

        if (DamageStatus.RESOLVED.equals(dmg.getStatus())) {
            throw new IllegalStateException("Lỗi " + dmg.getDamageCode() + " đã được khắc phục trước đó.");
        }
        String vendor = asString(payload.get("repairVendor"));
        if (!StringUtils.hasText(vendor)) {
            throw new IllegalArgumentException("Vui lòng nhập tên gara / đơn vị sửa chữa bên ngoài.");
        }

        dmg.setRepairVendor(vendor.trim());
        if (payload.containsKey("repairPlan")) dmg.setRepairPlan(asString(payload.get("repairPlan")));
        if (payload.containsKey("estimatedRepairCost")) {
            dmg.setEstimatedRepairCost(parseDecimal(payload.get("estimatedRepairCost"), dmg.getEstimatedRepairCost()));
        }
        if (payload.containsKey("estimatedCompletionDate")) {
            dmg.setEstimatedCompletionDate(parseDateTime(asString(payload.get("estimatedCompletionDate"))));
        }
        if (payload.containsKey("repairNotes")) dmg.setRepairNotes(asString(payload.get("repairNotes")));
        dmg.setRepairStartedAt(LocalDateTime.now());
        dmg.setStatus(DamageStatus.UNDER_REPAIR);
        dmg.setUpdatedBy(actor);
        dmg.setUpdatedAt(LocalDateTime.now());

        VehicleDamage saved = damageRepository.save(dmg);

        Vehicle vehicle = dmg.getVehicle();
        if (asBoolean(payload.get("lockVehicleForRepair"), true) && !VehicleStatus.RENTED.equals(vehicle.getStatus())) {
            vehicle.setStatus(VehicleStatus.REPAIRING);
        }
        syncVehicleDamageStatus(vehicle);
        vehicleRepository.save(vehicle);

        userService.logAudit(actor, "Sent vehicle " + vehicle.getPlateNumber()
                + " to external garage '" + vendor + "' for " + saved.getDamageCode());
        return saved;
    }

    @Override
    @Transactional
    public VehicleDamage completeDamageRepair(Integer damageId, Integer actorUserId, Map<String, Object> payload) {
        VehicleDamage dmg = getDamageOrThrow(damageId);
        User actor = requireActor(actorUserId);
        assertStationPermission(actor, dmg.getVehicle());

        String summary = asString(payload.get("repairSummary"));
        if (!StringUtils.hasText(summary)) {
            throw new IllegalArgumentException("Vui lòng nhập nội dung đã sửa chữa trước khi xác nhận hoàn tất.");
        }

        dmg.setRepairSummary(summary.trim());
        if (payload.containsKey("actualRepairCost")) {
            dmg.setActualRepairCost(parseDecimal(payload.get("actualRepairCost"), BigDecimal.ZERO));
        }
        if (payload.containsKey("repairVendor") && StringUtils.hasText(asString(payload.get("repairVendor")))) {
            dmg.setRepairVendor(asString(payload.get("repairVendor")).trim());
        }
        if (payload.containsKey("afterPhotos")) {
            dmg.setAfterPhotos(toJsonArray(payload.get("afterPhotos")));
        }
        if (payload.containsKey("afterVideos")) {
            dmg.setAfterVideos(toJsonArray(payload.get("afterVideos")));
        }
        if (payload.containsKey("repairNotes")) {
            dmg.setRepairNotes(asString(payload.get("repairNotes")));
        }
        dmg.setRepairCompletedAt(LocalDateTime.now());
        dmg.setStatus(DamageStatus.RESOLVED);
        dmg.setUpdatedBy(actor);
        dmg.setUpdatedAt(LocalDateTime.now());

        // Rule #9: NEVER delete the damage record — keep full before/after history forever!
        VehicleDamage saved = damageRepository.save(dmg);

        Vehicle vehicle = dmg.getVehicle();
        syncVehicleDamageStatus(vehicle);
        boolean stillUnsafe = hasUnsafeActiveDamage(vehicle.getVehicleId());
        boolean stillUnderRepair = hasUnderRepairDamage(vehicle.getVehicleId());
        if (!stillUnsafe && !stillUnderRepair
                && (VehicleStatus.REPAIRING.equals(vehicle.getStatus())
                || VehicleStatus.TEMPORARILY_UNAVAILABLE.equals(vehicle.getStatus()))) {
            if (Boolean.TRUE.equals(vehicle.getRequiresCleaning())) {
                vehicle.setStatus(VehicleStatus.CLEANING);
            } else if (hasInProgressMaintenance(vehicle.getVehicleId())) {
                vehicle.setStatus(VehicleStatus.MAINTENANCE);
            } else {
                vehicle.setStatus(VehicleStatus.AVAILABLE);
            }
        }
        vehicleRepository.save(vehicle);

        userService.logAudit(actor, "Completed repair for " + saved.getDamageCode()
                + " (cost=" + saved.getActualRepairCost() + ") — moved out of active damages, preserved in history");
        return saved;
    }

    @Override
    public List<Map<String, Object>> searchDamages(Map<String, String> filters) {
        List<VehicleDamage> all = damageRepository.findAllByOrderByDetectedAtDesc();
        return filterDamages(all, filters).stream().map(this::toDamageDto).toList();
    }

    @Override
    @Transactional
    public Vehicle updateMaintenanceSchedule(Integer vehicleId, Integer actorUserId, Map<String, Object> payload) {
        Vehicle vehicle = getVehicleOrThrow(vehicleId);
        User actor = requireActor(actorUserId);
        assertStationPermission(actor, vehicle);

        MaintenanceCycleType cycleType = parseEnum(
                MaintenanceCycleType.class,
                asString(payload.get("maintenanceCycleType")),
                vehicle.getMaintenanceCycleType() != null ? vehicle.getMaintenanceCycleType() : MaintenanceCycleType.NONE
        );
        vehicle.setMaintenanceCycleType(cycleType);

        if (payload.containsKey("maintenanceIntervalDays")) {
            vehicle.setMaintenanceIntervalDays(parseInteger(payload.get("maintenanceIntervalDays")));
        }
        if (payload.containsKey("maintenanceIntervalKm")) {
            vehicle.setMaintenanceIntervalKm(parseDecimal(payload.get("maintenanceIntervalKm"), null));
        }
        if (payload.containsKey("lastMaintenanceDate") && StringUtils.hasText(asString(payload.get("lastMaintenanceDate")))) {
            vehicle.setLastMaintenanceDate(Date.valueOf(LocalDate.parse(asString(payload.get("lastMaintenanceDate")).substring(0, 10))));
        }
        if (payload.containsKey("lastMaintenanceMileage")) {
            vehicle.setLastMaintenanceMileage(parseDecimal(payload.get("lastMaintenanceMileage"), vehicle.getLastMaintenanceMileage()));
        }

        // Allow explicit override of nextMaintenanceDate / nextMaintenanceMileage, or compute from cycle
        if (payload.containsKey("nextMaintenanceDate") && StringUtils.hasText(asString(payload.get("nextMaintenanceDate")))) {
            vehicle.setNextMaintenanceDate(Date.valueOf(LocalDate.parse(asString(payload.get("nextMaintenanceDate")).substring(0, 10))));
        } else {
            recomputeNextMaintenanceSchedule(vehicle);
        }
        if (payload.containsKey("nextMaintenanceMileage") && payload.get("nextMaintenanceMileage") != null
                && !payload.get("nextMaintenanceMileage").toString().isBlank()) {
            vehicle.setNextMaintenanceMileage(parseDecimal(payload.get("nextMaintenanceMileage"), vehicle.getNextMaintenanceMileage()));
        }

        Vehicle saved = vehicleRepository.save(vehicle);
        userService.logAudit(actor, "Updated maintenance cycle for " + vehicle.getPlateNumber() + " -> " + cycleType);
        return saved;
    }

    @Override
    public Map<String, Object> getMaintenanceOverview(Integer actorUserId, Integer stationId) {
        User actor = resolveActor(actorUserId);
        List<Vehicle> vehicles;
        if (actor != null && UserRole.STAFF.equals(actor.getRole()) && actor.getStation() != null) {
            vehicles = vehicleRepository.findByStationStationId(actor.getStation().getStationId());
        } else if (stationId != null) {
            vehicles = vehicleRepository.findByStationStationId(stationId);
        } else {
            vehicles = vehicleRepository.findAll();
        }

        List<Map<String, Object>> schedules = new ArrayList<>();
        int overdueCount = 0;
        int upcomingCount = 0;

        for (Vehicle v : vehicles) {
            String dueStatus = computeMaintenanceDueStatus(v);
            if ("OVERDUE".equals(dueStatus)) overdueCount++;
            if ("UPCOMING".equals(dueStatus)) upcomingCount++;

            List<Maintenance> records = maintenanceRepository.findByVehicleVehicleId(v.getVehicleId())
                    .stream()
                    .sorted((a, b) -> Integer.compare(
                            b.getMaintenanceId() != null ? b.getMaintenanceId() : 0,
                            a.getMaintenanceId() != null ? a.getMaintenanceId() : 0))
                    .toList();

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("vehicleId", v.getVehicleId());
            row.put("plateNumber", v.getPlateNumber());
            row.put("modelName", v.getModel() != null ? v.getModel().getModelName() : "EV");
            row.put("stationName", v.getStation() != null ? v.getStation().getName() : "—");
            row.put("operationalStatus", v.getStatus() != null ? v.getStatus().name() : null);
            row.put("mileage", v.getMileage());
            row.put("maintenanceCycleType", v.getMaintenanceCycleType() != null ? v.getMaintenanceCycleType().name() : "NONE");
            row.put("maintenanceIntervalDays", v.getMaintenanceIntervalDays());
            row.put("maintenanceIntervalKm", v.getMaintenanceIntervalKm());
            row.put("lastMaintenanceDate", v.getLastMaintenanceDate());
            row.put("lastMaintenanceMileage", v.getLastMaintenanceMileage());
            row.put("nextMaintenanceDate", v.getNextMaintenanceDate());
            row.put("nextMaintenanceMileage", v.getNextMaintenanceMileage());
            row.put("dueStatus", dueStatus);
            row.put("records", records.stream().map(this::toMaintenanceDto).toList());
            schedules.add(row);
        }

        Map<String, Object> overview = new LinkedHashMap<>();
        overview.put("totalVehicles", vehicles.size());
        overview.put("overdueCount", overdueCount);
        overview.put("upcomingCount", upcomingCount);
        overview.put("schedules", schedules);
        return overview;
    }

    @Override
    @Transactional
    public Maintenance createMaintenanceRecord(Integer vehicleId, Integer actorUserId, Map<String, Object> payload) {
        Vehicle vehicle = getVehicleOrThrow(vehicleId);
        User actor = requireActor(actorUserId);
        assertStationPermission(actor, vehicle);

        String issue = asString(payload.get("issueDescription"));
        if (!StringUtils.hasText(issue)) {
            throw new IllegalArgumentException("Vui lòng nhập nội dung bảo dưỡng.");
        }

        Maintenance m = new Maintenance();
        m.setVehicle(vehicle);
        m.setStation(vehicle.getStation());
        m.setStaff(actor);
        m.setUpdatedBy(actor);
        m.setIssueDescription(issue.trim());
        m.setMaintenanceType(StringUtils.hasText(asString(payload.get("maintenanceType")))
                ? asString(payload.get("maintenanceType")).trim()
                : "Bảo dưỡng định kỳ");
        m.setVendorName(asString(payload.get("vendorName")));
        m.setCost(parseDecimal(payload.get("cost"), null));
        m.setMileageAtMaintenance(parseDecimal(payload.get("mileageAtMaintenance"), vehicle.getMileage()));
        m.setScheduledAt(parseDateTime(asString(payload.get("scheduledAt"))) != null
                ? parseDateTime(asString(payload.get("scheduledAt")))
                : LocalDateTime.now());
        m.setRemarks(asString(payload.get("remarks")));
        m.setPhotos(toJsonArray(payload.get("photos")));
        m.setVideos(toJsonArray(payload.get("videos")));

        MaintenanceStatus status = parseEnum(MaintenanceStatus.class, asString(payload.get("status")), MaintenanceStatus.OPEN);
        m.setStatus(status);
        if (MaintenanceStatus.IN_PROGRESS.equals(status) && !VehicleStatus.RENTED.equals(vehicle.getStatus())) {
            vehicle.setStatus(VehicleStatus.MAINTENANCE);
            vehicleRepository.save(vehicle);
        }
        Maintenance saved = maintenanceRepository.save(m);
        userService.logAudit(actor, "Created maintenance record #" + saved.getMaintenanceId() + " for " + vehicle.getPlateNumber());
        return saved;
    }

    @Override
    @Transactional
    public Maintenance completeMaintenanceRecord(Integer maintenanceId, Integer actorUserId, Map<String, Object> payload) {
        Maintenance m = maintenanceRepository.findById(maintenanceId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phiếu bảo dưỡng #" + maintenanceId));
        User actor = requireActor(actorUserId);
        Vehicle vehicle = m.getVehicle();
        assertStationPermission(actor, vehicle);

        m.setStatus(MaintenanceStatus.CLOSED);
        m.setClosedAt(LocalDateTime.now());
        m.setUpdatedBy(actor);
        if (payload.containsKey("remarks")) m.setRemarks(asString(payload.get("remarks")));
        if (payload.containsKey("vendorName") && StringUtils.hasText(asString(payload.get("vendorName")))) {
            m.setVendorName(asString(payload.get("vendorName")).trim());
        }
        if (payload.containsKey("cost")) {
            m.setCost(parseDecimal(payload.get("cost"), m.getCost()));
        }
        BigDecimal km = parseDecimal(payload.get("mileageAtMaintenance"), vehicle.getMileage());
        m.setMileageAtMaintenance(km);
        if (payload.containsKey("photos")) m.setPhotos(toJsonArray(payload.get("photos")));
        if (payload.containsKey("videos")) m.setVideos(toJsonArray(payload.get("videos")));

        Maintenance saved = maintenanceRepository.save(m);

        // Only update actual completion date/mileage when physically confirmed!
        vehicle.setLastMaintenanceDate(Date.valueOf(LocalDate.now()));
        if (km != null) {
            vehicle.setLastMaintenanceMileage(km);
            if (vehicle.getMileage() == null || km.compareTo(vehicle.getMileage()) > 0) {
                vehicle.setMileage(km);
            }
        }
        recomputeNextMaintenanceSchedule(vehicle);

        if (VehicleStatus.MAINTENANCE.equals(vehicle.getStatus())) {
            if (hasUnsafeActiveDamage(vehicle.getVehicleId())) {
                vehicle.setStatus(VehicleStatus.TEMPORARILY_UNAVAILABLE);
            } else if (Boolean.TRUE.equals(vehicle.getRequiresCleaning())) {
                vehicle.setStatus(VehicleStatus.CLEANING);
            } else {
                vehicle.setStatus(VehicleStatus.AVAILABLE);
            }
        }
        vehicleRepository.save(vehicle);

        userService.logAudit(actor, "Completed maintenance #" + maintenanceId + " for " + vehicle.getPlateNumber());
        return saved;
    }

    @Override
    public Map<String, Object> getVehicleHistory(Integer vehicleId) {
        Vehicle vehicle = getVehicleOrThrow(vehicleId);
        List<Contract> contracts = contractRepository.findByVehicleVehicleId(vehicleId).stream()
                .sorted((a, b) -> Integer.compare(
                        b.getContractId() != null ? b.getContractId() : 0,
                        a.getContractId() != null ? a.getContractId() : 0))
                .toList();
        List<VehicleConditionReport> reports = reportRepository.findByVehicleVehicleIdOrderByReportTimeDesc(vehicleId);
        List<VehicleDamage> damages = damageRepository.findByVehicleVehicleIdOrderByDetectedAtDesc(vehicleId);
        List<VehicleCleaningLog> cleanings = cleaningLogRepository.findByVehicleVehicleIdOrderByCleanedAtDesc(vehicleId);
        List<Maintenance> maintenances = maintenanceRepository.findByVehicleVehicleId(vehicleId).stream()
                .sorted((a, b) -> Integer.compare(
                        b.getMaintenanceId() != null ? b.getMaintenanceId() : 0,
                        a.getMaintenanceId() != null ? a.getMaintenanceId() : 0))
                .toList();

        BigDecimal totalRepairCost = damages.stream()
                .map(VehicleDamage::getActualRepairCost)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalMaintenanceCost = maintenances.stream()
                .map(Maintenance::getCost)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> history = new LinkedHashMap<>();
        history.put("vehicle", vehicle);
        history.put("operationalStatus", vehicle.getStatus() != null ? vehicle.getStatus().name() : null);
        history.put("damageStatus", resolveEffectiveDamageStatus(damages).name());
        history.put("maintenanceDueStatus", computeMaintenanceDueStatus(vehicle));
        history.put("galleryMedia", parseStringList(vehicle.getGalleryMedia()));
        history.put("contracts", contracts.stream().map(this::summarizeContract).toList());
        history.put("inspectionReports", reports.stream().map(this::summarizeReport).toList());
        history.put("damages", damages.stream().map(this::toDamageDto).toList());
        history.put("cleaningLogs", cleanings.stream().map(this::summarizeCleaning).toList());
        history.put("maintenanceRecords", maintenances.stream().map(this::toMaintenanceDto).toList());
        history.put("dispatchHistory", dispatchLogRepository.findByVehicleVehicleIdOrderByDispatchedAtDesc(vehicleId)
                .stream().map(this::toDispatchDto).toList());
        history.put("totalRepairCost", totalRepairCost);
        history.put("totalMaintenanceCost", totalMaintenanceCost);
        return history;
    }

    @Override
    @Transactional
    public Map<String, Object> dispatchVehicle(Integer vehicleId, Integer actorUserId, Integer toStationId, String reason) {
        if (toStationId == null) {
            throw new IllegalArgumentException("Vui lòng chọn trạm đích để điều phối xe.");
        }
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe #" + vehicleId));
        if (VehicleStatus.RENTED.equals(vehicle.getStatus())) {
            throw new IllegalStateException("Xe đang được khách thuê (RENTED), không thể điều phối sang trạm khác.");
        }
        Station fromStation = vehicle.getStation();
        if (fromStation == null) {
            throw new IllegalStateException("Xe hiện chưa thuộc trạm nào.");
        }
        if (fromStation.getStationId().equals(toStationId)) {
            throw new IllegalArgumentException("Trạm đích phải khác trạm hiện tại của xe.");
        }
        Station toStation = stationRepository.findById(toStationId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trạm đích #" + toStationId));
        User actor = actorUserId != null ? userRepository.findById(actorUserId).orElse(null) : null;

        vehicle.setStation(toStation);
        vehicleRepository.save(vehicle);

        VehicleDispatchLog log = VehicleDispatchLog.builder()
                .vehicle(vehicle)
                .fromStation(fromStation)
                .toStation(toStation)
                .dispatchedBy(actor)
                .reason(reason != null && !reason.trim().isEmpty() ? reason.trim() : "Điều phối cân bằng đội xe giữa các trạm")
                .dispatchedAt(LocalDateTime.now())
                .build();
        VehicleDispatchLog saved = dispatchLogRepository.save(log);

        userService.logAudit(actor, "Dispatched vehicle " + vehicle.getPlateNumber()
                + " from " + fromStation.getName() + " to " + toStation.getName());
        return toDispatchDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getDispatchHistory(Integer vehicleId) {
        List<VehicleDispatchLog> logs = vehicleId != null
                ? dispatchLogRepository.findByVehicleVehicleIdOrderByDispatchedAtDesc(vehicleId)
                : dispatchLogRepository.findAllByOrderByDispatchedAtDesc();
        return logs.stream().map(this::toDispatchDto).toList();
    }

    private Map<String, Object> toDispatchDto(VehicleDispatchLog log) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("dispatchId", log.getDispatchId());
        Vehicle v = log.getVehicle();
        dto.put("vehicleId", v != null ? v.getVehicleId() : null);
        dto.put("plateNumber", v != null ? v.getPlateNumber() : null);
        String modelName = v != null && v.getModel() != null
                ? ((v.getModel().getBrand() != null ? v.getModel().getBrand() + " " : "")
                + (v.getModel().getModelName() != null ? v.getModel().getModelName() : "")).trim()
                : "";
        dto.put("vehicleName", modelName);
        dto.put("fromStationId", log.getFromStation() != null ? log.getFromStation().getStationId() : null);
        dto.put("fromStationName", log.getFromStation() != null ? log.getFromStation().getName() : null);
        dto.put("toStationId", log.getToStation() != null ? log.getToStation().getStationId() : null);
        dto.put("toStationName", log.getToStation() != null ? log.getToStation().getName() : null);
        dto.put("dispatchedById", log.getDispatchedBy() != null ? log.getDispatchedBy().getUserId() : null);
        dto.put("dispatchedByName", log.getDispatchedBy() != null ? log.getDispatchedBy().getName() : "Quản trị viên");
        dto.put("reason", log.getReason());
        dto.put("dispatchedAt", log.getDispatchedAt());
        return dto;
    }

    @Override
    public Map<String, Object> getCustomerHistory(Integer customerId) {
        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khách hàng #" + customerId));
        List<Contract> contracts = contractRepository.findByUserUserId(customerId).stream()
                .sorted((a, b) -> Integer.compare(
                        b.getContractId() != null ? b.getContractId() : 0,
                        a.getContractId() != null ? a.getContractId() : 0))
                .toList();
        List<VehicleDamage> damages = damageRepository.findByCustomerUserIdOrderByDetectedAtDesc(customerId);
        List<Map<String, Object>> inspections = new ArrayList<>();
        List<Payment> payments = new ArrayList<>();
        for (Contract c : contracts) {
            reportRepository.findByContractContractIdOrderByReportTimeAsc(c.getContractId())
                    .forEach(r -> inspections.add(summarizeReport(r)));
            payments.addAll(paymentRepository.findByContractContractId(c.getContractId()));
        }

        Map<String, Object> customerInfo = new LinkedHashMap<>();
        customerInfo.put("userId", customer.getUserId());
        customerInfo.put("name", customer.getName());
        customerInfo.put("email", customer.getEmail());
        customerInfo.put("phone", customer.getPhone());
        customerInfo.put("address", customer.getAddress());
        customerInfo.put("dateOfBirth", customer.getDateOfBirth());
        customerInfo.put("status", customer.getStatus() != null ? customer.getStatus().name() : null);
        customerInfo.put("personalIdImage", customer.getPersonalIdImage());
        customerInfo.put("licenseImage", customer.getLicenseImage());

        Map<String, Object> history = new LinkedHashMap<>();
        history.put("customer", customerInfo);
        history.put("contracts", contracts.stream().map(this::summarizeContract).toList());
        history.put("inspectionReports", inspections);
        history.put("damages", damages.stream().map(this::toDamageDto).toList());
        history.put("payments", payments);
        return history;
    }

    @Override
    public Map<String, Object> searchLifecycleRecords(Map<String, String> filters) {
        String customerName = lower(filters.get("customerName"));
        String phone = lower(filters.get("phone"));
        Integer customerId = parseInteger(filters.get("customerId"));
        Integer vehicleId = parseInteger(filters.get("vehicleId"));
        String plateNumber = lower(filters.get("plateNumber"));
        Integer contractId = parseInteger(filters.get("contractId"));
        String rentalDate = filters.get("rentalDate");
        String returnDate = filters.get("returnDate");

        List<Contract> matchedContracts = contractRepository.findAll().stream()
                .filter(c -> contractId == null || Objects.equals(c.getContractId(), contractId))
                .filter(c -> customerId == null || (c.getUser() != null && Objects.equals(c.getUser().getUserId(), customerId)))
                .filter(c -> !StringUtils.hasText(customerName) || (c.getUser() != null && lower(c.getUser().getName()).contains(customerName)))
                .filter(c -> !StringUtils.hasText(phone) || (c.getUser() != null && lower(c.getUser().getPhone()).contains(phone)))
                .filter(c -> vehicleId == null || (c.getVehicle() != null && Objects.equals(c.getVehicle().getVehicleId(), vehicleId)))
                .filter(c -> !StringUtils.hasText(plateNumber) || (c.getVehicle() != null && lower(c.getVehicle().getPlateNumber()).contains(plateNumber)))
                .filter(c -> !StringUtils.hasText(rentalDate) || (c.getStartTime() != null && c.getStartTime().toLocalDate().toString().equals(rentalDate.trim())))
                .filter(c -> !StringUtils.hasText(returnDate) || ((c.getActualReturnTime() != null && c.getActualReturnTime().toLocalDate().toString().equals(returnDate.trim()))
                        || (c.getEndTime() != null && c.getEndTime().toLocalDate().toString().equals(returnDate.trim()))))
                .sorted((a, b) -> Integer.compare(
                        b.getContractId() != null ? b.getContractId() : 0,
                        a.getContractId() != null ? a.getContractId() : 0))
                .toList();

        List<VehicleDamage> matchedDamages = filterDamages(damageRepository.findAllByOrderByDetectedAtDesc(), filters);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contracts", matchedContracts.stream().map(this::summarizeContract).toList());
        result.put("damages", matchedDamages.stream().map(this::toDamageDto).toList());
        return result;
    }

    @Override
    public Map<String, Object> getContractLifecycleForViewer(Integer contractId) {
        Contract contract = contractRepository.findById(contractId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + contractId));
        List<VehicleConditionReport> reports = reportRepository.findByContractContractIdOrderByReportTimeAsc(contractId);
        List<VehicleDamage> contractDamages = damageRepository.findByContractContractIdOrderByDetectedAtDesc(contractId);
        List<VehicleCleaningLog> cleanings = cleaningLogRepository.findByContractContractIdOrderByCleanedAtDesc(contractId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contractId", contractId);
        result.put("inspectionReports", reports.stream().map(this::summarizeReport).toList());
        result.put("damages", contractDamages.stream().map(this::toDamageDto).toList());
        result.put("cleaningLogs", cleanings.stream().map(this::summarizeCleaning).toList());
        return result;
    }

    @Override
    public void syncVehicleDamageStatus(Vehicle vehicle) {
        if (vehicle == null || vehicle.getVehicleId() == null) return;
        List<VehicleDamage> all = damageRepository.findByVehicleVehicleIdOrderByDetectedAtDesc(vehicle.getVehicleId());
        vehicle.setDamageStatus(resolveEffectiveDamageStatus(all));
    }

    private VehicleDamageStatus resolveEffectiveDamageStatus(List<VehicleDamage> all) {
        if (all == null || all.isEmpty()) return VehicleDamageStatus.NO_DAMAGE;
        List<VehicleDamage> active = all.stream()
                .filter(d -> !DamageStatus.RESOLVED.equals(d.getStatus()))
                .toList();
        if (active.isEmpty()) return VehicleDamageStatus.RESOLVED;
        if (active.stream().anyMatch(d -> DamageStatus.UNDER_REPAIR.equals(d.getStatus()))) {
            return VehicleDamageStatus.UNDER_REPAIR;
        }
        if (active.stream().anyMatch(d -> DamageStatus.PENDING_VERIFICATION.equals(d.getStatus()))) {
            return VehicleDamageStatus.PENDING_VERIFICATION;
        }
        if (active.stream().anyMatch(d -> DamageStatus.PENDING_ACTION.equals(d.getStatus()))) {
            return VehicleDamageStatus.PENDING_ACTION;
        }
        return VehicleDamageStatus.NEW_DAMAGE;
    }

    private boolean hasUnsafeActiveDamage(Integer vehicleId) {
        return damageRepository.findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(vehicleId, DamageStatus.RESOLVED)
                .stream()
                .anyMatch(d -> Boolean.TRUE.equals(d.getAffectsSafety()));
    }

    private boolean hasUnderRepairDamage(Integer vehicleId) {
        return damageRepository.findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(vehicleId, DamageStatus.RESOLVED)
                .stream()
                .anyMatch(d -> DamageStatus.UNDER_REPAIR.equals(d.getStatus()));
    }

    private boolean hasInProgressMaintenance(Integer vehicleId) {
        return maintenanceRepository.findByVehicleVehicleId(vehicleId)
                .stream()
                .anyMatch(m -> MaintenanceStatus.IN_PROGRESS.equals(m.getStatus()));
    }

    private void recomputeNextMaintenanceSchedule(Vehicle vehicle) {
        MaintenanceCycleType cycle = vehicle.getMaintenanceCycleType();
        if (cycle == null || MaintenanceCycleType.NONE.equals(cycle)) {
            vehicle.setNextMaintenanceDate(null);
            vehicle.setNextMaintenanceMileage(null);
            return;
        }

        LocalDate baseDate = vehicle.getLastMaintenanceDate() != null
                ? vehicle.getLastMaintenanceDate().toLocalDate()
                : LocalDate.now();
        BigDecimal baseKm = vehicle.getLastMaintenanceMileage() != null
                ? vehicle.getLastMaintenanceMileage()
                : (vehicle.getMileage() != null ? vehicle.getMileage() : BigDecimal.ZERO);

        switch (cycle) {
            case EVERY_3_MONTHS -> vehicle.setNextMaintenanceDate(Date.valueOf(baseDate.plusMonths(3)));
            case EVERY_6_MONTHS -> vehicle.setNextMaintenanceDate(Date.valueOf(baseDate.plusMonths(6)));
            case EVERY_12_MONTHS -> vehicle.setNextMaintenanceDate(Date.valueOf(baseDate.plusMonths(12)));
            case CUSTOM_DAYS -> {
                int days = vehicle.getMaintenanceIntervalDays() != null && vehicle.getMaintenanceIntervalDays() > 0
                        ? vehicle.getMaintenanceIntervalDays() : 90;
                vehicle.setNextMaintenanceDate(Date.valueOf(baseDate.plusDays(days)));
            }
            case BY_MILEAGE -> {
                BigDecimal stepKm = vehicle.getMaintenanceIntervalKm() != null
                        && vehicle.getMaintenanceIntervalKm().compareTo(BigDecimal.ZERO) > 0
                        ? vehicle.getMaintenanceIntervalKm()
                        : new BigDecimal("5000");
                vehicle.setNextMaintenanceMileage(baseKm.add(stepKm));
            }
            default -> { /* NONE */ }
        }
    }

    private String computeMaintenanceDueStatus(Vehicle vehicle) {
        MaintenanceCycleType cycle = vehicle.getMaintenanceCycleType();
        if (cycle == null || MaintenanceCycleType.NONE.equals(cycle)) {
            return "UNSCHEDULED";
        }
        LocalDate today = LocalDate.now();
        boolean overdue = false;
        boolean upcoming = false;

        if (vehicle.getNextMaintenanceDate() != null) {
            long daysUntil = ChronoUnit.DAYS.between(today, vehicle.getNextMaintenanceDate().toLocalDate());
            if (daysUntil < 0) overdue = true;
            else if (daysUntil <= UPCOMING_MAINTENANCE_DAYS) upcoming = true;
        }
        if (vehicle.getNextMaintenanceMileage() != null && vehicle.getMileage() != null) {
            BigDecimal kmRemaining = vehicle.getNextMaintenanceMileage().subtract(vehicle.getMileage());
            if (kmRemaining.compareTo(BigDecimal.ZERO) <= 0) overdue = true;
            else if (kmRemaining.compareTo(UPCOMING_MAINTENANCE_KM) <= 0) upcoming = true;
        }
        if (overdue) return "OVERDUE";
        if (upcoming) return "UPCOMING";
        return (vehicle.getNextMaintenanceDate() != null || vehicle.getNextMaintenanceMileage() != null) ? "OK" : "UNSCHEDULED";
    }

    private List<VehicleDamage> filterDamages(List<VehicleDamage> list, Map<String, String> filters) {
        if (filters == null || filters.isEmpty()) return list;
        Integer vehicleId = parseInteger(filters.get("vehicleId"));
        String plate = lower(filters.get("plateNumber"));
        Integer customerId = parseInteger(filters.get("customerId"));
        String customerName = lower(filters.get("customerName"));
        String phone = lower(filters.get("phone"));
        Integer contractId = parseInteger(filters.get("contractId"));
        String status = filters.get("status");
        String originType = filters.get("originType");
        String damageDate = filters.get("damageDate");
        String query = lower(filters.get("q"));

        return list.stream()
                .filter(d -> vehicleId == null || (d.getVehicle() != null && Objects.equals(d.getVehicle().getVehicleId(), vehicleId)))
                .filter(d -> !StringUtils.hasText(plate) || (d.getVehicle() != null && lower(d.getVehicle().getPlateNumber()).contains(plate)))
                .filter(d -> customerId == null || (d.getCustomer() != null && Objects.equals(d.getCustomer().getUserId(), customerId)))
                .filter(d -> !StringUtils.hasText(customerName) || (d.getCustomer() != null && lower(d.getCustomer().getName()).contains(customerName)))
                .filter(d -> !StringUtils.hasText(phone) || (d.getCustomer() != null && lower(d.getCustomer().getPhone()).contains(phone)))
                .filter(d -> contractId == null || (d.getContract() != null && Objects.equals(d.getContract().getContractId(), contractId)))
                .filter(d -> !StringUtils.hasText(status) || (d.getStatus() != null && d.getStatus().name().equalsIgnoreCase(status.trim())))
                .filter(d -> !StringUtils.hasText(originType) || (d.getOriginType() != null && d.getOriginType().name().equalsIgnoreCase(originType.trim())))
                .filter(d -> !StringUtils.hasText(damageDate) || (d.getDetectedAt() != null && d.getDetectedAt().toLocalDate().toString().equals(damageDate.trim())))
                .filter(d -> !StringUtils.hasText(query)
                        || lower(d.getDamageCode()).contains(query)
                        || lower(d.getLocation()).contains(query)
                        || lower(d.getDescription()).contains(query)
                        || (d.getVehicle() != null && lower(d.getVehicle().getPlateNumber()).contains(query))
                        || (d.getCustomer() != null && (lower(d.getCustomer().getName()).contains(query) || lower(d.getCustomer().getPhone()).contains(query))))
                .toList();
    }

    private Map<String, Object> toDamageDto(VehicleDamage d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("damageId", d.getDamageId());
        m.put("damageCode", d.getDamageCode());
        m.put("vehicleId", d.getVehicle() != null ? d.getVehicle().getVehicleId() : null);
        m.put("plateNumber", d.getVehicle() != null ? d.getVehicle().getPlateNumber() : null);
        m.put("modelName", d.getVehicle() != null && d.getVehicle().getModel() != null ? d.getVehicle().getModel().getModelName() : null);
        m.put("inspectionReportId", d.getInspectionReport() != null ? d.getInspectionReport().getReportId() : null);
        m.put("contractId", d.getContract() != null ? d.getContract().getContractId() : null);
        m.put("customerId", d.getCustomer() != null ? d.getCustomer().getUserId() : null);
        m.put("customerName", d.getCustomer() != null ? d.getCustomer().getName() : null);
        m.put("customerPhone", d.getCustomer() != null ? d.getCustomer().getPhone() : null);
        m.put("recordedByName", d.getRecordedBy() != null ? d.getRecordedBy().getName() : null);
        m.put("updatedByName", d.getUpdatedBy() != null ? d.getUpdatedBy().getName() : null);
        m.put("originType", d.getOriginType() != null ? d.getOriginType().name() : null);
        m.put("location", d.getLocation());
        m.put("description", d.getDescription());
        m.put("severity", d.getSeverity() != null ? d.getSeverity().name() : null);
        m.put("affectsSafety", Boolean.TRUE.equals(d.getAffectsSafety()));
        m.put("status", d.getStatus() != null ? d.getStatus().name() : null);
        m.put("customerResponsible", d.getCustomerResponsible());
        m.put("detectedAt", d.getDetectedAt());
        m.put("beforePhotos", parseStringList(d.getBeforePhotos()));
        m.put("beforeVideos", parseStringList(d.getBeforeVideos()));
        m.put("notes", d.getNotes());
        m.put("repairPlan", d.getRepairPlan());
        m.put("estimatedRepairCost", d.getEstimatedRepairCost());
        m.put("estimatedCompletionDate", d.getEstimatedCompletionDate());
        m.put("repairVendor", d.getRepairVendor());
        m.put("repairStartedAt", d.getRepairStartedAt());
        m.put("repairCompletedAt", d.getRepairCompletedAt());
        m.put("repairSummary", d.getRepairSummary());
        m.put("actualRepairCost", d.getActualRepairCost());
        m.put("afterPhotos", parseStringList(d.getAfterPhotos()));
        m.put("afterVideos", parseStringList(d.getAfterVideos()));
        m.put("repairNotes", d.getRepairNotes());
        m.put("updatedAt", d.getUpdatedAt());
        return m;
    }

    private Map<String, Object> summarizeReport(VehicleConditionReport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("reportId", r.getReportId());
        m.put("contractId", r.getContract() != null ? r.getContract().getContractId() : null);
        m.put("vehicleId", r.getVehicle() != null ? r.getVehicle().getVehicleId() : null);
        m.put("plateNumber", r.getVehicle() != null ? r.getVehicle().getPlateNumber() : null);
        m.put("reportType", r.getReportType() != null ? r.getReportType().name() : null);
        m.put("reportTime", r.getReportTime());
        m.put("battery", r.getBattery());
        m.put("mileage", r.getMileage());
        m.put("exteriorNotes", r.getExteriorNotes());
        m.put("interiorNotes", r.getInteriorNotes());
        m.put("criticalPartsNotes", r.getCriticalPartsNotes());
        m.put("damageDescription", r.getDamageDescription());
        m.put("photos", parseStringList(r.getPhotos()));
        m.put("videos", parseStringList(r.getVideos()));
        m.put("existingDamageSnapshot", r.getExistingDamageSnapshot());
        m.put("evidenceStatus", r.getEvidenceStatus());
        m.put("staffName", r.getStaff() != null ? r.getStaff().getName() : "Nhân viên trạm EVR");
        return m;
    }

    private Map<String, Object> summarizeCleaning(VehicleCleaningLog c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cleaningId", c.getCleaningId());
        m.put("vehicleId", c.getVehicle() != null ? c.getVehicle().getVehicleId() : null);
        m.put("contractId", c.getContract() != null ? c.getContract().getContractId() : null);
        m.put("staffName", c.getStaff() != null ? c.getStaff().getName() : "Nhân viên trạm EVR");
        m.put("cleanedExterior", Boolean.TRUE.equals(c.getCleanedExterior()));
        m.put("cleanedInterior", Boolean.TRUE.equals(c.getCleanedInterior()));
        m.put("vacuumed", Boolean.TRUE.equals(c.getVacuumed()));
        m.put("wipedSeatsAndDashboard", Boolean.TRUE.equals(c.getWipedSeatsAndDashboard()));
        m.put("cleanedTrunk", Boolean.TRUE.equals(c.getCleanedTrunk()));
        m.put("checkedAccessories", Boolean.TRUE.equals(c.getCheckedAccessories()));
        m.put("notes", c.getNotes());
        m.put("photos", parseStringList(c.getPhotos()));
        m.put("status", c.getStatus());
        m.put("cleanedAt", c.getCleanedAt());
        return m;
    }

    private Map<String, Object> toMaintenanceDto(Maintenance mt) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("maintenanceId", mt.getMaintenanceId());
        m.put("vehicleId", mt.getVehicle() != null ? mt.getVehicle().getVehicleId() : null);
        m.put("plateNumber", mt.getVehicle() != null ? mt.getVehicle().getPlateNumber() : null);
        m.put("maintenanceType", mt.getMaintenanceType());
        m.put("issueDescription", mt.getIssueDescription());
        m.put("vendorName", mt.getVendorName());
        m.put("cost", mt.getCost());
        m.put("mileageAtMaintenance", mt.getMileageAtMaintenance());
        m.put("status", mt.getStatus() != null ? mt.getStatus().name() : null);
        m.put("scheduledAt", mt.getScheduledAt());
        m.put("closedAt", mt.getClosedAt());
        m.put("remarks", mt.getRemarks());
        m.put("photos", parseStringList(mt.getPhotos()));
        m.put("videos", parseStringList(mt.getVideos()));
        m.put("staffName", mt.getStaff() != null ? mt.getStaff().getName() : null);
        m.put("updatedByName", mt.getUpdatedBy() != null ? mt.getUpdatedBy().getName() : null);
        return m;
    }

    private Map<String, Object> summarizeContract(Contract c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("contractId", c.getContractId());
        m.put("status", c.getStatus() != null ? c.getStatus().name() : null);
        m.put("startTime", c.getStartTime());
        m.put("endTime", c.getEndTime());
        m.put("actualReturnTime", c.getActualReturnTime());
        m.put("totalPrice", c.getTotalPrice());
        m.put("vehicleId", c.getVehicle() != null ? c.getVehicle().getVehicleId() : null);
        m.put("plateNumber", c.getVehicle() != null ? c.getVehicle().getPlateNumber() : null);
        m.put("modelName", c.getVehicle() != null && c.getVehicle().getModel() != null ? c.getVehicle().getModel().getModelName() : null);
        m.put("customerId", c.getUser() != null ? c.getUser().getUserId() : null);
        m.put("customerName", c.getUser() != null ? c.getUser().getName() : null);
        m.put("customerPhone", c.getUser() != null ? c.getUser().getPhone() : null);
        m.put("stationName", c.getStation() != null ? c.getStation().getName() : null);
        return m;
    }

    private Vehicle getVehicleOrThrow(Integer vehicleId) {
        return vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe #" + vehicleId));
    }

    private VehicleDamage getDamageOrThrow(Integer damageId) {
        return damageRepository.findById(damageId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hồ sơ lỗi #" + damageId));
    }

    private User resolveActor(Integer actorUserId) {
        if (actorUserId == null) return null;
        return userRepository.findById(actorUserId).orElse(null);
    }

    private User requireActor(Integer actorUserId) {
        if (actorUserId == null) throw new IllegalArgumentException("Thiếu mã nhân viên/quản trị viên thực hiện");
        return userRepository.findById(actorUserId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người thực hiện #" + actorUserId));
    }

    private void assertStationPermission(User actor, Vehicle vehicle) {
        if (actor == null || vehicle == null) return;
        if (UserRole.ADMIN.equals(actor.getRole())) return;
        if (UserRole.STAFF.equals(actor.getRole()) && actor.getStation() != null && vehicle.getStation() != null
                && !actor.getStation().getStationId().equals(vehicle.getStation().getStationId())) {
            throw new IllegalStateException("Nhân viên chỉ được quản lý xe thuộc chi nhánh được phân công.");
        }
    }

    private VehicleStatus parseVehicleStatus(String raw) {
        String normalized = raw.trim();
        for (VehicleStatus s : VehicleStatus.values()) {
            if (s.name().equalsIgnoreCase(normalized) || s.getValue().equalsIgnoreCase(normalized)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Trạng thái xe không hợp lệ: " + raw);
    }

    private <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, E fallback) {
        if (!StringUtils.hasText(raw)) return fallback;
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private String asString(Object obj) {
        return obj == null ? null : obj.toString();
    }

    private boolean asBoolean(Object obj, boolean fallback) {
        if (obj == null) return fallback;
        if (obj instanceof Boolean b) return b;
        return Boolean.parseBoolean(obj.toString());
    }

    private BigDecimal parseDecimal(Object obj, BigDecimal fallback) {
        if (obj == null || obj.toString().isBlank()) return fallback;
        try {
            return new BigDecimal(obj.toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private Integer parseInteger(Object obj) {
        if (obj == null || obj.toString().isBlank()) return null;
        try {
            return Integer.valueOf(obj.toString().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private LocalDateTime parseDateTime(String raw) {
        if (!StringUtils.hasText(raw)) return null;
        String trimmed = raw.trim();
        try {
            return LocalDateTime.parse(trimmed);
        } catch (Exception ignored) {
            try {
                return LocalDate.parse(trimmed.substring(0, Math.min(10, trimmed.length()))).atStartOfDay();
            } catch (Exception ignored2) {
                return null;
            }
        }
    }

    private String lower(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private List<String> parseStringList(String raw) {
        if (!StringUtils.hasText(raw)) return Collections.emptyList();
        String trimmed = raw.trim();
        if (trimmed.startsWith("[")) {
            try {
                return objectMapper.readValue(trimmed, new TypeReference<>() {});
            } catch (Exception ignored) {
                // fallback to comma split
            }
        }
        return Arrays.stream(trimmed.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    private String toJsonArray(Object raw) {
        if (raw == null) return null;
        if (raw instanceof List<?> list) {
            List<String> cleaned = list.stream()
                    .filter(Objects::nonNull)
                    .map(Object::toString)
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .toList();
            return cleaned.isEmpty() ? null : writeJsonSafe(cleaned);
        }
        String str = raw.toString().trim();
        if (str.isEmpty()) return null;
        if (str.startsWith("[")) return str;
        List<String> split = Arrays.stream(str.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
        return split.isEmpty() ? null : writeJsonSafe(split);
    }

    private String writeJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
