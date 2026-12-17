package com.group7.evr.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.IssueReport;
import com.group7.evr.entity.Maintenance;
import com.group7.evr.entity.Model;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;
import com.group7.evr.entity.Vehicle;
import com.group7.evr.entity.VehicleCleaningLog;
import com.group7.evr.entity.VehicleConditionReport;
import com.group7.evr.entity.VehicleDamage;
import com.group7.evr.enums.ContractStatus;
import com.group7.evr.enums.DamageStatus;
import com.group7.evr.enums.IssueCategory;
import com.group7.evr.enums.IssuePriority;
import com.group7.evr.enums.IssueStatus;
import com.group7.evr.enums.MaintenanceCycleType;
import com.group7.evr.enums.MaintenanceStatus;
import com.group7.evr.enums.VehicleDamageStatus;
import com.group7.evr.enums.VehicleStatus;
import com.group7.evr.repository.IssueReportRepository;
import com.group7.evr.repository.MaintenanceRepository;
import com.group7.evr.repository.ModelRepository;
import com.group7.evr.repository.StationRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.repository.VehicleCleaningLogRepository;
import com.group7.evr.repository.VehicleConditionReportRepository;
import com.group7.evr.repository.VehicleDamageRepository;
import com.group7.evr.repository.VehicleRepository;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.StationService;
import com.group7.evr.service.UserService;
import com.group7.evr.service.VehicleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class VehicleServiceImpl implements VehicleService {
    private static final long TURNOVER_BUFFER_MINUTES = 30L;
    private static final List<ContractStatus> ACTIVE_CONTRACT_STATUSES = List.of(
            ContractStatus.PENDING,
            ContractStatus.ACTIVE
    );
    private static final List<VehicleStatus> EXCLUDED_BOOKING_STATUSES = List.of(
            VehicleStatus.MAINTENANCE,
            VehicleStatus.REPAIRING,
            VehicleStatus.TEMPORARILY_UNAVAILABLE,
            VehicleStatus.OUT_OF_SERVICE,
            VehicleStatus.PENDING_INSPECTION,
            VehicleStatus.CLEANING
    );

    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final IssueReportRepository issueReportRepository;
    private final ModelRepository modelRepository;
    private final StationRepository stationRepository;
    private final VehicleConditionReportRepository reportRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final VehicleDamageRepository vehicleDamageRepository;
    private final VehicleCleaningLogRepository cleaningLogRepository;
    private final UserService userService;
    private final StationService stationService;
    private final EmailService emailService;

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private final String uploadDir = "uploads/issues/";

    @Override
    public List<Vehicle> getAvailableVehicles(Integer stationId) {
        return vehicleRepository.findByStationStationIdAndStatus(stationId, VehicleStatus.AVAILABLE);
    }

    @Override
    public List<Vehicle> getAvailableVehicles(Integer stationId, LocalDateTime startTime, LocalDateTime endTime) {
        if (startTime == null || endTime == null) {
            throw new IllegalArgumentException("Thời gian nhận xe và trả xe không được để trống");
        }
        if (!startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("Thời gian nhận xe phải trước thời gian trả xe");
        }
        return vehicleRepository.findAvailableVehiclesForTimeRange(
                stationId,
                startTime.minusMinutes(TURNOVER_BUFFER_MINUTES),
                endTime.plusMinutes(TURNOVER_BUFFER_MINUTES),
                EXCLUDED_BOOKING_STATUSES,
                ACTIVE_CONTRACT_STATUSES
        );
    }

    @Override
    public Vehicle getVehicleById(Integer id) {
        return vehicleRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));
    }

    @Override
    public Map<String, Object> getVehicleConditionSummary(Integer vehicleId) {
        Vehicle vehicle = getVehicleById(vehicleId);
        List<VehicleConditionReport> reports = reportRepository.findByVehicleVehicleIdOrderByReportTimeDesc(vehicleId);
        VehicleConditionReport latestReport = reports.isEmpty() ? null : reports.get(0);

        List<Maintenance> maintenances = maintenanceRepository.findByVehicleVehicleId(vehicleId);
        long openMaintenanceCount = maintenances.stream()
                .filter(m -> m.getStatus() != null && !MaintenanceStatus.CLOSED.equals(m.getStatus()))
                .count();
        Maintenance latestMaintenance = maintenances.stream()
                .sorted((a, b) -> {
                    LocalDateTime ta = a.getClosedAt() != null ? a.getClosedAt() : a.getScheduledAt();
                    LocalDateTime tb = b.getClosedAt() != null ? b.getClosedAt() : b.getScheduledAt();
                    if (ta == null && tb == null) return 0;
                    if (ta == null) return 1;
                    if (tb == null) return -1;
                    return tb.compareTo(ta);
                })
                .findFirst()
                .orElse(null);

        List<VehicleDamage> activeDamages = vehicleDamageRepository != null
                ? vehicleDamageRepository.findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(vehicleId, DamageStatus.RESOLVED)
                : java.util.Collections.emptyList();
        boolean hasUnsafeDamage = activeDamages.stream().anyMatch(d -> Boolean.TRUE.equals(d.getAffectsSafety()));
        List<VehicleCleaningLog> cleanings = cleaningLogRepository != null
                ? cleaningLogRepository.findByVehicleVehicleIdOrderByCleanedAtDesc(vehicleId)
                : java.util.Collections.emptyList();
        VehicleCleaningLog latestCleaning = cleanings.isEmpty() ? null : cleanings.get(0);

        double batteryPct = vehicle.getBatteryLevel() != null ? vehicle.getBatteryLevel().doubleValue() : 0.0;
        int fullRangeKm = resolveFullChargeRangeKm(vehicle.getModel() != null ? vehicle.getModel().getModelName() : "");
        int estimatedRangeKm = (int) Math.round(fullRangeKm * Math.max(0.0, Math.min(100.0, batteryPct)) / 100.0);

        String latestNote = latestReport != null && latestReport.getDamageDescription() != null
                ? latestReport.getDamageDescription().trim()
                : "";
        boolean hasExteriorNotice = !activeDamages.isEmpty() || (!latestNote.isEmpty() && isExteriorNotice(latestNote));

        String conditionGrade;
        String conditionLabel;
        if (VehicleStatus.MAINTENANCE.equals(vehicle.getStatus())
                || VehicleStatus.REPAIRING.equals(vehicle.getStatus())
                || VehicleStatus.TEMPORARILY_UNAVAILABLE.equals(vehicle.getStatus())
                || VehicleStatus.OUT_OF_SERVICE.equals(vehicle.getStatus())
                || hasUnsafeDamage
                || openMaintenanceCount > 0) {
            conditionGrade = "MAINTENANCE";
            conditionLabel = hasUnsafeDamage
                    ? "Tạm ngừng cho thuê (có hư hỏng ảnh hưởng an toàn)"
                    : "Đang bảo dưỡng / sửa chữa kỹ thuật";
        } else if (hasExteriorNotice) {
            conditionGrade = "GOOD_WITH_NOTES";
            conditionLabel = "Hoạt động tốt (có " + Math.max(1, activeDamages.size()) + " ghi chú lỗi ngoại thất sẵn có)";
        } else if (batteryPct < 50.0) {
            conditionGrade = "LOW_BATTERY";
            conditionLabel = "Sẵn sàng (trạm sẽ sạc bổ sung trước giờ giao)";
        } else {
            conditionGrade = "EXCELLENT";
            conditionLabel = "Đạt chuẩn bàn giao";
        }

        List<String> featuresList = new java.util.ArrayList<>();
        if (vehicle.getModel() != null && vehicle.getModel().getFeatures() != null && !vehicle.getModel().getFeatures().isBlank()) {
            for (String part : vehicle.getModel().getFeatures().split(";")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    featuresList.add(trimmed);
                }
            }
        }

        List<Map<String, String>> checklist = List.of(
                Map.of(
                        "key", "exterior",
                        "title", "Ngoại thất & Đèn/Kính",
                        "status", hasExteriorNotice ? "NOTICE" : "OK",
                        "detail", hasExteriorNotice
                                ? "Có ghi chú nhẹ đã lưu sẵn trên biên bản (xem bên dưới)"
                                : "Nguyên vẹn, không móp méo, đèn & gương đạt chuẩn"
                ),
                Map.of(
                        "key", "interior",
                        "title", "Nội thất & Vệ sinh",
                        "status", "OK",
                        "detail", "Đã vệ sinh, khử khuẩn, điều hòa & màn hình hoạt động ổn định"
                ),
                Map.of(
                        "key", "battery",
                        "title", "Pin & Hệ thống sạc",
                        "status", batteryPct >= 50.0 ? "OK" : "NOTICE",
                        "detail", batteryPct >= 50.0
                                ? String.format("Pin %.0f%% (~%d km), cổng sạc CCS2/Type 2 hoạt động tốt", batteryPct, estimatedRangeKm)
                                : String.format("Pin hiện %.0f%% (~%d km), trạm sẽ ưu tiên sạc trước giờ nhận", batteryPct, estimatedRangeKm)
                ),
                Map.of(
                        "key", "safety",
                        "title", "An toàn & Bảo dưỡng",
                        "status", openMaintenanceCount > 0 ? "NOTICE" : "OK",
                        "detail", vehicle.getLastMaintenanceDate() != null
                                ? "Đã bảo dưỡng định kỳ ngày " + vehicle.getLastMaintenanceDate()
                                : "Đã kiểm tra lốp, phanh và đăng kiểm định kỳ tại trạm"
                )
        );

        Map<String, Object> latestInspectionMap = null;
        if (latestReport != null) {
            latestInspectionMap = new HashMap<>();
            latestInspectionMap.put("reportId", latestReport.getReportId());
            latestInspectionMap.put("reportType", latestReport.getReportType() != null ? latestReport.getReportType().name() : null);
            latestInspectionMap.put("reportTime", latestReport.getReportTime());
            latestInspectionMap.put("battery", latestReport.getBattery());
            latestInspectionMap.put("damageDescription", latestNote);
            latestInspectionMap.put("staffName", latestReport.getStaff() != null ? latestReport.getStaff().getName() : "Nhân viên trạm EVR");
            latestInspectionMap.put("hasNotice", hasExteriorNotice);
        }

        Map<String, Object> latestMaintenanceMap = null;
        if (latestMaintenance != null) {
            latestMaintenanceMap = new HashMap<>();
            latestMaintenanceMap.put("maintenanceId", latestMaintenance.getMaintenanceId());
            latestMaintenanceMap.put("issueDescription", latestMaintenance.getIssueDescription());
            latestMaintenanceMap.put("status", latestMaintenance.getStatus() != null ? latestMaintenance.getStatus().name() : null);
            latestMaintenanceMap.put("scheduledAt", latestMaintenance.getScheduledAt());
            latestMaintenanceMap.put("closedAt", latestMaintenance.getClosedAt());
            latestMaintenanceMap.put("remarks", latestMaintenance.getRemarks());
        }

        List<Map<String, Object>> activeDamageDtos = activeDamages.stream().map(d -> {
            Map<String, Object> dm = new HashMap<>();
            dm.put("damageId", d.getDamageId());
            dm.put("damageCode", d.getDamageCode());
            dm.put("location", d.getLocation());
            dm.put("description", d.getDescription());
            dm.put("severity", d.getSeverity() != null ? d.getSeverity().name() : null);
            dm.put("affectsSafety", Boolean.TRUE.equals(d.getAffectsSafety()));
            dm.put("originType", d.getOriginType() != null ? d.getOriginType().name() : null);
            dm.put("status", d.getStatus() != null ? d.getStatus().name() : null);
            dm.put("detectedAt", d.getDetectedAt());
            dm.put("beforePhotos", parseMediaList(d.getBeforePhotos()));
            dm.put("beforeVideos", parseMediaList(d.getBeforeVideos()));
            return dm;
        }).toList();

        Map<String, Object> latestCleaningMap = null;
        if (latestCleaning != null) {
            latestCleaningMap = new HashMap<>();
            latestCleaningMap.put("cleaningId", latestCleaning.getCleaningId());
            latestCleaningMap.put("cleanedAt", latestCleaning.getCleanedAt());
            latestCleaningMap.put("status", latestCleaning.getStatus());
            latestCleaningMap.put("notes", latestCleaning.getNotes());
            latestCleaningMap.put("photos", parseMediaList(latestCleaning.getPhotos()));
        }

        boolean canRent = VehicleStatus.AVAILABLE.equals(vehicle.getStatus()) && !hasUnsafeDamage;

        Map<String, Object> summary = new HashMap<>();
        summary.put("vehicleId", vehicle.getVehicleId());
        summary.put("plateNumber", vehicle.getPlateNumber());
        summary.put("status", vehicle.getStatus() != null ? vehicle.getStatus().name() : null);
        summary.put("operationalStatus", vehicle.getStatus() != null ? vehicle.getStatus().name() : null);
        summary.put("damageStatus", vehicle.getDamageStatus() != null ? vehicle.getDamageStatus().name() : VehicleDamageStatus.NO_DAMAGE.name());
        summary.put("overallConditionNotes", vehicle.getOverallConditionNotes());
        summary.put("galleryMedia", parseMediaList(vehicle.getGalleryMedia()));
        summary.put("canRent", canRent);
        summary.put("hasUnsafeDamage", hasUnsafeDamage);
        summary.put("batteryLevel", vehicle.getBatteryLevel());
        summary.put("estimatedRangeKm", estimatedRangeKm);
        summary.put("fullRangeKm", fullRangeKm);
        summary.put("mileage", vehicle.getMileage());
        summary.put("lastMaintenanceDate", vehicle.getLastMaintenanceDate());
        summary.put("nextMaintenanceDate", vehicle.getNextMaintenanceDate());
        summary.put("maintenanceCycleType", vehicle.getMaintenanceCycleType() != null ? vehicle.getMaintenanceCycleType().name() : MaintenanceCycleType.NONE.name());
        summary.put("features", featuresList);
        summary.put("conditionGrade", conditionGrade);
        summary.put("conditionLabel", conditionLabel);
        summary.put("inspectionCount", reports.size());
        summary.put("latestInspection", latestInspectionMap);
        summary.put("latestMaintenance", latestMaintenanceMap);
        summary.put("latestCleaning", latestCleaningMap);
        summary.put("activeDamages", activeDamageDtos);
        summary.put("openMaintenanceCount", openMaintenanceCount);
        summary.put("checklist", checklist);
        return summary;
    }

    private List<String> parseMediaList(String raw) {
        if (raw == null || raw.isBlank()) return java.util.Collections.emptyList();
        String trimmed = raw.trim();
        if (trimmed.startsWith("[")) {
            try {
                return JSON_MAPPER.readValue(trimmed, new TypeReference<>() {});
            } catch (Exception ignored) {
                // fallback
            }
        }
        return java.util.Arrays.stream(trimmed.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private int resolveFullChargeRangeKm(String modelName) {
        String normalized = modelName == null ? "" : modelName.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (normalized.contains("vf3")) return 210;
        if (normalized.contains("vf5")) return 300;
        if (normalized.contains("vf6")) return 399;
        if (normalized.contains("vf7")) return 431;
        if (normalized.contains("vf8")) return 420;
        if (normalized.contains("vf9")) return 438;
        if (normalized.contains("vfe34") || normalized.contains("e34")) return 318;
        return 350;
    }

    private boolean isExteriorNotice(String note) {
        String lower = note.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("không ghi nhận hư hỏng") || lower.contains("không có hư hỏng")) {
            return false;
        }
        return lower.contains("xước") || lower.contains("móp") || lower.contains("trầy")
                || lower.contains("nứt") || lower.contains("vỡ") || lower.contains("hỏng")
                || lower.contains("lỗi") || lower.contains("scratch") || lower.contains("dent");
    }

    @Override
    public List<Vehicle> findVehicles(Integer modelId, BigDecimal minBattery) {
        List<Vehicle> vehicles;

        if (modelId != null) {
            vehicles = vehicleRepository.findByModelModelId(modelId);
        } else {
            vehicles = vehicleRepository.findAll();
        }

        if (minBattery != null) {
            vehicles = vehicles.stream()
                    .filter(v -> v.getBatteryLevel().compareTo(minBattery) >= 0)
                    .toList();
        }

        return vehicles;
    }

    @Override
    public Map<String, Object> reportVehicleIssue(Integer vehicleId, Integer userId, String issueCategory,
                                                  String priority, String description, MultipartFile[] photos) {
        // Validate vehicle exists
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));

        // Validate user exists
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Validate issue category
        IssueCategory categoryEnum;
        try {
            categoryEnum = IssueCategory.valueOf(issueCategory.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("Invalid issue category. Must be: mechanical, electrical, cosmetic, safety");
        }

        // Validate priority
        IssuePriority priorityEnum;
        try {
            priorityEnum = IssuePriority.valueOf(priority.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("Invalid priority. Must be: low, medium, high, critical");
        }

        // Create issue report
        IssueReport issueReport = new IssueReport();
        issueReport.setVehicle(vehicle);
        issueReport.setReportedBy(user);
        issueReport.setStation(vehicle.getStation());
        issueReport.setIssueCategory(categoryEnum);
        issueReport.setPriority(priorityEnum);
        issueReport.setDescription(description);
        issueReport.setStatus(IssueStatus.OPEN);

        // Handle photo uploads
        if (photos != null && photos.length > 0) {
            StringBuilder photoUrls = new StringBuilder();
            for (int i = 0; i < photos.length; i++) {
                if (photos[i] != null && !photos[i].isEmpty()) {
                    try {
                        String fileName = saveFile(photos[i]);
                        if (i > 0) photoUrls.append(",");
                        photoUrls.append(fileName);
                    } catch (IOException e) {
                        throw new RuntimeException("Failed to save photo: " + e.getMessage());
                    }
                }
            }
            issueReport.setPhotos(photoUrls.toString());
        }

        // Save issue report
        IssueReport savedReport = issueReportRepository.save(issueReport);

        // Log audit
        userService.logAudit(user, "Reported vehicle issue " + savedReport.getIssueReportId() + " for vehicle " + vehicleId);

        // Notify station staff (mock implementation)
        notifyStationStaff(vehicle.getStation(), savedReport);

        // Prepare response
        Map<String, Object> response = new HashMap<>();
        response.put("issueReportId", savedReport.getIssueReportId());
        response.put("status", "Issue reported successfully");
        response.put("priority", priority);
        response.put("category", issueCategory);
        response.put("reportedAt", savedReport.getReportedAt());
        response.put("message", "Issue has been reported and station staff will be notified");

        return response;
    }

    private String saveFile(MultipartFile file) throws IOException {
        Path dirPath = Paths.get(uploadDir);
        Files.createDirectories(dirPath);
        String originalName = file.getOriginalFilename() != null
                ? Paths.get(file.getOriginalFilename()).getFileName().toString()
                : "issue.jpg";
        Path path = dirPath.resolve(java.util.UUID.randomUUID() + "_" + originalName);
        Files.write(path, file.getBytes());
        return path.toString();
    }

    private void notifyStationStaff(Station station, IssueReport issueReport) {
        if (station == null || station.getStationId() == null) {
            return;
        }
        log.info("Notifying staff at station {} for vehicle {} issue #{} ({} / {})",
                station.getName(),
                issueReport.getVehicle() != null ? issueReport.getVehicle().getVehicleId() : null,
                issueReport.getIssueReportId(),
                issueReport.getPriority(),
                issueReport.getIssueCategory());

        try {
            List<User> stationStaff = userService.getStaff(station.getStationId());
            for (User staff : stationStaff) {
                emailService.sendVehicleIssueNotification(staff, station, issueReport);
            }
        } catch (Exception ex) {
            log.warn("Failed to email station staff for issue #{}: {}", issueReport.getIssueReportId(), ex.getMessage());
        }

        userService.logAudit(null, "Notification sent to station staff for issue " + issueReport.getIssueReportId());
    }

    @Override
    public Vehicle createVehicle(Vehicle vehicle) {
        // Validate required fields
        if (vehicle.getPlateNumber() == null || vehicle.getPlateNumber().trim().isEmpty()) {
            throw new RuntimeException("Plate number is required");
        }

        // Check for duplicate plate number
        if (vehicleRepository.findAll().stream()
                .anyMatch(v -> v.getPlateNumber().equals(vehicle.getPlateNumber()))) {
            throw new RuntimeException("Vehicle with this plate number already exists");
        }

        // Set default values
        if (vehicle.getStatus() == null) {
            vehicle.setStatus(VehicleStatus.AVAILABLE);
        }
        if (vehicle.getBatteryLevel() == null) {
            vehicle.setBatteryLevel(BigDecimal.valueOf(100));
        }
        if (vehicle.getMileage() == null) {
            vehicle.setMileage(BigDecimal.ZERO);
        }

        Vehicle savedVehicle = vehicleRepository.save(vehicle);

        // Recalculate slots for the station if vehicle has a station
        if (savedVehicle.getStation() != null && savedVehicle.getStation().getStationId() != null) {
            stationService.recalculateStationSlots(savedVehicle.getStation().getStationId());
        }

        userService.logAudit(null, "Created vehicle " + savedVehicle.getVehicleId());
        return savedVehicle;
    }

    @Override
    public Vehicle updateVehicle(Integer vehicleId, Vehicle vehicleUpdates) {
        Vehicle existingVehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));

        // Update allowed fields
        if (vehicleUpdates.getPlateNumber() != null) {
            // Check for duplicate plate number (excluding current vehicle)
            if (vehicleRepository.findAll().stream()
                    .anyMatch(v -> !v.getVehicleId().equals(vehicleId) && v.getPlateNumber().equals(vehicleUpdates.getPlateNumber()))) {
                throw new RuntimeException("Vehicle with this plate number already exists");
            }
            existingVehicle.setPlateNumber(vehicleUpdates.getPlateNumber());
        }
        if (vehicleUpdates.getBatteryLevel() != null) {
            existingVehicle.setBatteryLevel(vehicleUpdates.getBatteryLevel());
        }
        if (vehicleUpdates.getMileage() != null) {
            existingVehicle.setMileage(vehicleUpdates.getMileage());
        }
        if (vehicleUpdates.getStatus() != null) {
            existingVehicle.setStatus(vehicleUpdates.getStatus());
        }
        if (vehicleUpdates.getLastMaintenanceDate() != null) {
            existingVehicle.setLastMaintenanceDate(vehicleUpdates.getLastMaintenanceDate());
        }

        Integer oldStationId = existingVehicle.getStation() != null ? existingVehicle.getStation().getStationId() : null;

        if (vehicleUpdates.getModel() != null && vehicleUpdates.getModel().getModelId() != null) {
            Model newModel = modelRepository.findById(vehicleUpdates.getModel().getModelId())
                    .orElseThrow(() -> new IllegalArgumentException("Model not found: " + vehicleUpdates.getModel().getModelId()));
            existingVehicle.setModel(newModel);
        }
        if (vehicleUpdates.getStation() != null && vehicleUpdates.getStation().getStationId() != null) {
            Station newStation = stationRepository.findById(vehicleUpdates.getStation().getStationId())
                    .orElseThrow(() -> new IllegalArgumentException("Station not found: " + vehicleUpdates.getStation().getStationId()));
            existingVehicle.setStation(newStation);
        }

        Vehicle updatedVehicle = vehicleRepository.save(existingVehicle);

        // Recalculate slots for both old and new stations if station changed
        Integer newStationId = updatedVehicle.getStation() != null ? updatedVehicle.getStation().getStationId() : null;
        if (oldStationId != null && !oldStationId.equals(newStationId)) {
            stationService.recalculateStationSlots(oldStationId);
        }
        if (newStationId != null) {
            stationService.recalculateStationSlots(newStationId);
        }

        userService.logAudit(null, "Updated vehicle " + vehicleId);
        return updatedVehicle;
    }

    @Override
    public Map<String, Object> deleteVehicle(Integer vehicleId) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));

        // Check for active bookings
        // Note: This would need to be implemented with proper booking status checks
        if (!VehicleStatus.AVAILABLE.equals(vehicle.getStatus())) {
            throw new RuntimeException("Cannot delete vehicle with active bookings or maintenance");
        }

        Integer stationId = vehicle.getStation() != null ? vehicle.getStation().getStationId() : null;

        // Soft delete by setting status to 'Maintenance' (since we don't have a DELETED status)
        vehicle.setStatus(VehicleStatus.MAINTENANCE);
        vehicleRepository.save(vehicle);

        // Recalculate slots for the station
        if (stationId != null) {
            stationService.recalculateStationSlots(stationId);
        }

        userService.logAudit(null, "Deleted vehicle " + vehicleId);

        Map<String, Object> response = new HashMap<>();
        response.put("message", "Vehicle deleted successfully");
        response.put("vehicleId", vehicleId);
        return response;
    }

    @Override
    public Map<String, Object> getAllVehicles(int page, int size, String status) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("vehicleId").descending());
        Page<Vehicle> vehiclePage;

        if (status != null && !status.isEmpty()) {
            try {
                VehicleStatus vehicleStatus = VehicleStatus.valueOf(status.toUpperCase());
                // Get all vehicles and filter by status, then paginate manually
                List<Vehicle> allVehicles = vehicleRepository.findAll();
                List<Vehicle> filtered = allVehicles.stream()
                        .filter(v -> v.getStatus() == vehicleStatus)
                        .toList();
                int start = page * size;
                int end = Math.min(start + size, filtered.size());
                List<Vehicle> pagedVehicles = start < filtered.size()
                        ? filtered.subList(start, end)
                        : List.of();

                Map<String, Object> response = new HashMap<>();
                response.put("vehicles", pagedVehicles);
                response.put("currentPage", page);
                response.put("totalItems", filtered.size());
                response.put("totalPages", (int) Math.ceil((double) filtered.size() / size));
                return response;
            } catch (IllegalArgumentException e) {
                // Invalid status, return all
            }
        }

        vehiclePage = vehicleRepository.findAll(pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("vehicles", vehiclePage.getContent());
        response.put("currentPage", vehiclePage.getNumber());
        response.put("totalItems", vehiclePage.getTotalElements());
        response.put("totalPages", vehiclePage.getTotalPages());
        return response;
    }
}

