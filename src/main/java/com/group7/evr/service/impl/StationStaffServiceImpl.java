package com.group7.evr.service.impl;

import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.StationStaffService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class StationStaffServiceImpl implements StationStaffService {
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private BookingRepository bookingRepository;
    @Autowired
    private ContractRepository contractRepository;
    @Autowired
    private VehicleConditionReportRepository reportRepository;
    /* @Autowired
    private PaymentRepository paymentRepository; */
    @Autowired
    private FeedbackRepository feedbackRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;
    @Autowired
    private MaintenanceRepository maintenanceRepository;

    private final String uploadDir = "uploads/reports/"; // Configure properly (e.g., use S3 in production)

    @Override
    public List<Vehicle> getVehiclesByStatus(Integer staffId, String status) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new RuntimeException("Staff not found"));
        Integer stationId = staff.getStation() != null ? staff.getStation().getStationId() : null;
        if (stationId == null) {
            throw new RuntimeException("Staff not assigned to a station");
        }
        if ("Booked".equalsIgnoreCase(status) || "Contracted".equalsIgnoreCase(status)) {
            List<Contract> contracts = contractRepository.findByStationStationIdAndStatusIn(
                    stationId, List.of(ContractStatus.PENDING, ContractStatus.ACTIVE));
            return contracts.stream()
                    .map(Contract::getVehicle)
                    .filter(v -> v != null)
                    .distinct()
                    .toList();
        }
        // Map string to enum for repository
        VehicleStatus enumStatus = VehicleStatus.valueOf(status.toUpperCase());
        return vehicleRepository.findByStationStationIdAndStatus(stationId, enumStatus);
    }

    @Override
    public VehicleConditionReport createHandoverReport(Integer staffId, Integer contractId, Integer vehicleId,
                                                       BigDecimal battery, String damageDescription, MultipartFile[] photos,
                                                       String reportType) throws IOException {
        if (battery == null || battery.compareTo(BigDecimal.ZERO) < 0 || battery.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Mức pin phải nằm trong khoảng từ 0 đến 100%");
        }
        if (reportType == null || reportType.trim().isEmpty()) {
            throw new IllegalArgumentException("Loại biên bản bàn giao không được để trống");
        }

        ReportType parsedReportType = switch (reportType.trim().toUpperCase()) {
            case "PRE_RENTAL", "CHECK_IN" -> ReportType.PRE_RENTAL;
            case "POST_RENTAL", "CHECK_OUT" -> ReportType.POST_RENTAL;
            default -> throw new IllegalArgumentException("Loại biên bản không hợp lệ: " + reportType + " (chỉ hỗ trợ PRE_RENTAL hoặc POST_RENTAL)");
        };

        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên"));
        Contract contract = contractRepository.findById(contractId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + contractId));
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe #" + vehicleId));

        if (staff.getStation() == null || vehicle.getStation() == null
                || !vehicle.getStation().getStationId().equals(staff.getStation().getStationId())) {
            throw new IllegalStateException("Nhân viên không thuộc trạm quản lý xe này");
        }

        if (contract.getVehicle() != null && !contract.getVehicle().getVehicleId().equals(vehicleId)) {
            throw new IllegalArgumentException("Xe bàn giao không khớp với xe trong hợp đồng");
        }

        if (parsedReportType == ReportType.PRE_RENTAL) {
            assertHandoverTimeReached(contract);
        }

        VehicleConditionReport report = new VehicleConditionReport();
        report.setContract(contract);
        report.setVehicle(vehicle);
        report.setStaff(staff);
        report.setReportTime(LocalDateTime.now());
        report.setBattery(battery);
        report.setDamageDescription(damageDescription);
        if (photos != null && photos.length > 0) {
            StringBuilder photoUrls = new StringBuilder();
            for (MultipartFile photo : photos) {
                if (photo != null && !photo.isEmpty()) {
                    String fileName = saveFile(photo);
                    if (photoUrls.length() > 0) photoUrls.append(",");
                    photoUrls.append(fileName);
                }
            }
            report.setPhotos(photoUrls.toString());
        }
        report.setReportType(parsedReportType);

        vehicle.setBatteryLevel(battery);
        vehicleRepository.save(vehicle);

        VehicleConditionReport savedReport = reportRepository.save(report);
        logAudit(staff, "Created " + parsedReportType + " report for contract " + contractId);
        return savedReport;
    }

    @Override
    public List<VehicleConditionReport> getHandoverReportsByContract(Integer contractId) {
        return reportRepository.findByContractContractIdOrderByReportTimeAsc(contractId);
    }

    private static final int MAX_IMAGE_PAYLOAD_LENGTH = 2_000_000;

    private void assertHandoverTimeReached(Contract contract) {
        if (contract != null && contract.getStartTime() != null && LocalDateTime.now().isBefore(contract.getStartTime())) {
            java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
            throw new IllegalStateException(
                    "Chưa đến thời gian nhận xe theo hợp đồng (bắt đầu lúc " + contract.getStartTime().format(fmt)
                            + "). Nhân viên không được ký kích hoạt hoặc bàn giao xe trước giờ hẹn.");
        }
    }

    private void validateImageOrSignature(String value, String fieldLabel) {
        if (value == null || value.isBlank()) return;
        String trimmed = value.trim();
        if (trimmed.length() > MAX_IMAGE_PAYLOAD_LENGTH) {
            throw new IllegalArgumentException(fieldLabel + " vượt quá dung lượng tối đa cho phép");
        }
        if (trimmed.startsWith("data:")) {
            if (!trimmed.startsWith("data:image/png;base64,")
                    && !trimmed.startsWith("data:image/jpeg;base64,")
                    && !trimmed.startsWith("data:image/jpg;base64,")
                    && !trimmed.startsWith("data:image/webp;base64,")) {
                throw new IllegalArgumentException(fieldLabel + " chỉ hỗ trợ ảnh PNG, JPG hoặc WEBP");
            }
        } else if (trimmed.length() > 255) {
            throw new IllegalArgumentException(fieldLabel + " không hợp lệ");
        }
    }

    @Override
    public Contract signContract(Integer staffId, Integer contractId, String renterSignature, String staffSignature) {
        return signContract(staffId, contractId, renterSignature, staffSignature, null, null, null);
    }

    @Override
    public Contract signContract(Integer staffId, Integer contractId, String renterSignature, String staffSignature,
                                 String contractImage, String renterIdCardImage) {
        return signContract(staffId, contractId, renterSignature, staffSignature, contractImage, renterIdCardImage, null);
    }

    @Override
    public Contract signContract(Integer staffId, Integer contractId, String renterSignature, String staffSignature,
                                 String contractImage, String renterIdCardImage, String renterLicenseImage) {
        if (renterSignature == null || renterSignature.trim().isEmpty()
                || staffSignature == null || staffSignature.trim().isEmpty()) {
            throw new IllegalArgumentException("Chữ ký khách hàng và chữ ký nhân viên không được để trống");
        }
        validateImageOrSignature(renterSignature, "Chữ ký khách hàng");
        validateImageOrSignature(staffSignature, "Chữ ký nhân viên");
        validateImageOrSignature(contractImage, "Ảnh hợp đồng đã ký");
        validateImageOrSignature(renterIdCardImage, "Ảnh căn cước công dân");
        validateImageOrSignature(renterLicenseImage, "Ảnh giấy phép lái xe");

        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên"));
        Contract contract = contractRepository.findById(contractId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + contractId));

        if (staff.getStation() == null || contract.getStation() == null
                || !contract.getStation().getStationId().equals(staff.getStation().getStationId())) {
            throw new IllegalStateException("Nhân viên không thuộc trạm quản lý hợp đồng này");
        }

        if (ContractStatus.CANCELLED.equals(contract.getStatus())
                || ContractStatus.DENIED.equals(contract.getStatus())) {
            throw new IllegalStateException("Không thể ký hợp đồng đã hủy hoặc bị từ chối");
        }

        if (ContractStatus.COMPLETED.equals(contract.getStatus())) {
            throw new IllegalStateException("Hợp đồng đã hoàn tất, không thể ký lại");
        }

        assertHandoverTimeReached(contract);

        contract.setStaff(staff);
        // Preserve customer's original handwritten image signature if already signed earlier
        boolean existingIsImage = contract.getRenterSignature() != null
                && contract.getRenterSignature().trim().startsWith("data:image/");
        if (!existingIsImage) {
            contract.setRenterSignature(renterSignature.trim());
        }
        contract.setStaffSignature(staffSignature.trim());
        if (contractImage != null && !contractImage.trim().isEmpty()) {
            contract.setContractImage(contractImage.trim());
        }
        if (contract.getUser() != null) {
            User renter = contract.getUser();
            boolean renterModified = false;
            if (renterIdCardImage != null && !renterIdCardImage.trim().isEmpty()) {
                renter.setPersonalIdImage(renterIdCardImage.trim());
                renterModified = true;
            }
            if (renterLicenseImage != null && !renterLicenseImage.trim().isEmpty()) {
                renter.setLicenseImage(renterLicenseImage.trim());
                renterModified = true;
            }
            if (renterModified) {
                userRepository.save(renter);
            }
        }
        contract.setSignedAt(LocalDateTime.now());
        contract.setStatus(ContractStatus.ACTIVE);

        if (contract.getVehicle() != null) {
            Vehicle vehicle = contract.getVehicle();
            vehicle.setStatus(VehicleStatus.RENTED);
            vehicleRepository.save(vehicle);
        }

        Contract savedContract = contractRepository.save(contract);
        logAudit(staff, "Signed & activated contract " + savedContract.getContractId());
        return savedContract;
    }

    @Override
    public User verifyCustomer(Integer staffId, Integer userId) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new RuntimeException("Staff not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("Customer not found"));

        // Logic for verification (e.g., check personalIdImage, licenseImage)
        // Assume verification sets status to Active
        user.setStatus(UserStatus.ACTIVE);
        User updatedUser = userRepository.save(user);
        logAudit(staff, "Verified customer " + userId);
        return updatedUser;
    }


    @Override
    public Vehicle updateVehicleStatus(Integer staffId, Integer vehicleId, BigDecimal batteryLevel, BigDecimal mileage, String status) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new RuntimeException("Staff not found"));
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));

        // Validate staff's station
        if (!vehicle.getStation().getStationId().equals(staff.getStation().getStationId())) {
            throw new RuntimeException("Unauthorized station");
        }

        vehicle.setBatteryLevel(batteryLevel);
        vehicle.setMileage(mileage);
        vehicle.setStatus(VehicleStatus.valueOf(status.toUpperCase())); // Convert string to enum
        Vehicle updatedVehicle = vehicleRepository.save(vehicle);
        logAudit(staff, "Updated vehicle " + vehicleId + " status to " + status);
        return updatedVehicle;
    }

    @Override
    public Feedback reportVehicleIssue(Integer staffId, Integer vehicleId, String issueDescription) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new RuntimeException("Staff not found"));
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));

        // Validate staff's station
        if (!vehicle.getStation().getStationId().equals(staff.getStation().getStationId())) {
            throw new RuntimeException("Unauthorized station");
        }

        Feedback complaint = new Feedback();
        complaint.setContract(null); // No contract for maintenance issues
        complaint.setUser(staff); // Staff reporting
        complaint.setStaff(null);
        complaint.setType(FeedbackType.COMPLAINT);
        complaint.setComment(issueDescription + " for vehicle " + vehicleId);
        complaint.setStatus(ComplaintStatus.PENDING);
        Feedback savedComplaint = feedbackRepository.save(complaint);
        logAudit(staff, "Reported issue for vehicle " + vehicleId);
        return savedComplaint;
    }

    @Override
    public Maintenance createMaintenance(Integer staffId, Integer vehicleId, String issue, LocalDateTime scheduledAt) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên"));
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy xe"));
        if (staff.getStation() == null || vehicle.getStation() == null
                || !vehicle.getStation().getStationId().equals(staff.getStation().getStationId())) {
            throw new IllegalStateException("Nhân viên không thuộc trạm quản lý xe này");
        }
        if (VehicleStatus.RENTED.equals(vehicle.getStatus())) {
            throw new IllegalStateException("Không thể đưa xe đang cho thuê vào bảo trì");
        }

        vehicle.setStatus(VehicleStatus.MAINTENANCE);
        vehicleRepository.save(vehicle);

        Maintenance m = new Maintenance();
        m.setVehicle(vehicle);
        m.setStation(staff.getStation());
        m.setStaff(staff);
        m.setIssueDescription(issue);
        m.setStatus(MaintenanceStatus.OPEN);
        m.setScheduledAt(scheduledAt);
        Maintenance saved = maintenanceRepository.save(m);
        logAudit(staff, "Created maintenance " + saved.getMaintenanceId());
        return saved;
    }

    @Override
    public Maintenance updateMaintenance(Integer staffId, Integer maintenanceId, String status, String remarks) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên"));
        Maintenance m = maintenanceRepository.findById(maintenanceId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phiếu bảo trì #" + maintenanceId));
        if (staff.getStation() == null || m.getStation() == null
                || !m.getStation().getStationId().equals(staff.getStation().getStationId())) {
            throw new IllegalStateException("Nhân viên không thuộc trạm quản lý phiếu bảo trì này");
        }
        m.setStatus(MaintenanceStatus.fromString(status));
        m.setRemarks(remarks);
        if (MaintenanceStatus.CLOSED.equals(m.getStatus())) {
            m.setClosedAt(LocalDateTime.now());
        }
        Maintenance saved = maintenanceRepository.save(m);

        // Restore vehicle to AVAILABLE when closing maintenance if no other open maintenance remains
        if (MaintenanceStatus.CLOSED.equals(saved.getStatus()) && saved.getVehicle() != null) {
            Vehicle vehicle = saved.getVehicle();
            boolean hasOtherActive = maintenanceRepository.findByStationStationId(staff.getStation().getStationId()).stream()
                    .filter(other -> !other.getMaintenanceId().equals(saved.getMaintenanceId()))
                    .filter(other -> other.getVehicle() != null && other.getVehicle().getVehicleId().equals(vehicle.getVehicleId()))
                    .anyMatch(other -> other.getStatus() == MaintenanceStatus.OPEN || other.getStatus() == MaintenanceStatus.IN_PROGRESS);
            if (!hasOtherActive && VehicleStatus.MAINTENANCE.equals(vehicle.getStatus())) {
                vehicle.setStatus(VehicleStatus.AVAILABLE);
                vehicle.setLastMaintenanceDate(java.sql.Date.valueOf(java.time.LocalDate.now()));
                vehicleRepository.save(vehicle);
            }
        }

        logAudit(staff, "Updated maintenance " + maintenanceId + " to " + status);
        return saved;
    }

    @Override
    public List<Maintenance> listMaintenance(Integer staffId, String status) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên"));
        if (staff.getStation() == null || staff.getStation().getStationId() == null) {
            throw new IllegalStateException("Nhân viên chưa được phân công trạm");
        }
        List<Maintenance> stationRecords = maintenanceRepository.findByStationStationId(staff.getStation().getStationId());
        if (status != null && !status.trim().isEmpty()) {
            MaintenanceStatus targetStatus = MaintenanceStatus.fromString(status);
            return stationRecords.stream()
                    .filter(m -> targetStatus.equals(m.getStatus()))
                    .toList();
        }
        return stationRecords;
    }

    // ============ PRIVATE HELPER METHODS ============

    private String saveFile(MultipartFile file) throws IOException {
        Path dirPath = Paths.get(uploadDir);
        Files.createDirectories(dirPath);
        String originalName = file.getOriginalFilename() != null
                ? Paths.get(file.getOriginalFilename()).getFileName().toString()
                : "photo.jpg";
        String uniqueName = java.util.UUID.randomUUID() + "_" + originalName;
        Path path = dirPath.resolve(uniqueName);
        Files.write(path, file.getBytes());
        return path.toString();
    }

    private void logAudit(User user, String action) {
        AuditLog log = new AuditLog();
        log.setUser(user);
        log.setAction(action);
        log.setTimestamp(LocalDateTime.now());
        auditLogRepository.save(log);
    }
}