package com.group7.evr.controllers;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.entity.Contract;
import com.group7.evr.entity.User;
import com.group7.evr.service.*;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/staff")
@RequiredArgsConstructor
public class StaffMvcController {

    private final UserService userService;
    private final ContractService contractService;
    private final StationStaffService stationStaffService;
    private final ChargingWorkflowService chargingWorkflowService;
    private final BookingService bookingService;
    private final VehicleLifecycleService lifecycleService;
    private final StationService stationService;

    private User requireStaffOrAdmin(HttpSession session) {
        User u = (User) session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        if (u == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
        }
        return userService.getUserById(u.getUserId());
    }

    private Integer resolveStaffStationId(User user) {
        return user.getStation() != null ? user.getStation().getStationId() : null;
    }

    @GetMapping("/dashboard")
    public String dashboard(HttpSession session, Model model) {
        User staff = requireStaffOrAdmin(session);
        Integer stationId = resolveStaffStationId(staff);
        model.addAttribute("staff", staff);
        model.addAttribute("checkInQueue", stationId != null ? contractService.getCheckInQueue(staff.getUserId()) : List.of());
        model.addAttribute("returnQueue", stationId != null ? contractService.getReturnQueue(staff.getUserId()) : List.of());
        model.addAttribute("chargingOverview", chargingWorkflowService.getStaffMonitoringOverview(staff.getUserId(), stationId, null));
        model.addAttribute("maintenanceOverview", lifecycleService.getMaintenanceOverview(staff.getUserId(), stationId));
        return "staff/dashboard";
    }

    @GetMapping("/contracts")
    public String contracts(HttpSession session, Model model) {
        User staff = requireStaffOrAdmin(session);
        Integer stationId = resolveStaffStationId(staff);
        if (stationId != null) {
            model.addAttribute("staffContracts", contractService.getStaffContractsWithDetails(staff.getUserId()));
            model.addAttribute("checkInQueue", contractService.getCheckInQueue(staff.getUserId()));
            model.addAttribute("returnQueue", contractService.getReturnQueue(staff.getUserId()));
        } else {
            model.addAttribute("adminFallback", contractService.getAllContractsForAdmin(null, null));
        }
        return "staff/contracts";
    }

    @GetMapping("/contracts/{id}")
    public String contractDetail(@PathVariable Integer id, HttpSession session, Model model) {
        requireStaffOrAdmin(session);
        Map<String, Object> details = contractService.getContractFullDetails(id);
        model.addAttribute("details", details);
        model.addAttribute("contract", details.get("contract"));
        model.addAttribute("handoverReports", stationStaffService.getHandoverReportsByContract(id));
        model.addAttribute("lifecycle", lifecycleService.getContractLifecycleForViewer(id));
        return "staff/contract-detail";
    }

    @PostMapping("/contracts/{id}/handover")
    public String recordHandover(
            @PathVariable Integer id,
            @RequestParam BigDecimal batteryLevel,
            @RequestParam(required = false) BigDecimal odometerKm,
            @RequestParam(required = false) String damageDescription,
            @RequestParam(required = false) String cleanlinessStatus,
            @RequestParam(required = false) MultipartFile[] photos,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            Contract contract = contractService.getContractById(id);
            if (photos != null && photos.length > 0 && photos[0] != null && !photos[0].isEmpty()) {
                stationStaffService.createHandoverReport(
                        staff.getUserId(), id, contract.getVehicle().getVehicleId(),
                        batteryLevel, damageDescription, photos, "PRE_RENTAL");
            } else {
                Map<String, Object> payload = new HashMap<>();
                payload.put("battery", batteryLevel);
                if (odometerKm != null) payload.put("odometerKm", odometerKm);
                if (damageDescription != null) payload.put("damageDescription", damageDescription);
                if (cleanlinessStatus != null) payload.put("cleanlinessStatus", cleanlinessStatus);
                lifecycleService.recordHandoverInspection(id, staff.getUserId(), payload);
            }
            redirectAttributes.addFlashAttribute("successMessage", "Đã lập biên bản bàn giao xe (Pre-Rental).");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/contracts/" + id;
    }

    @PostMapping("/contracts/{id}/sign")
    public String signContract(
            @PathVariable Integer id,
            @RequestParam String renterSignature,
            @RequestParam String staffSignature,
            @RequestParam(required = false) String renterIdCardImage,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            stationStaffService.signContract(staff.getUserId(), id, renterSignature, staffSignature, null, renterIdCardImage);
            redirectAttributes.addFlashAttribute("successMessage", "Đã ký hợp đồng & giao xe thành công!");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/contracts/" + id;
    }

    @PostMapping("/contracts/{id}/deny")
    public String denyContract(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "Không đủ điều kiện nhận xe") String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            contractService.denyContract(id, staff, reason);
            redirectAttributes.addFlashAttribute("successMessage", "Đã từ chối hợp đồng #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/contracts/" + id;
    }

    @PostMapping("/contracts/{id}/return")
    public String returnContract(
            @PathVariable Integer id,
            @RequestParam(required = false) Double batteryLevel,
            @RequestParam(required = false) String damageDescription,
            @RequestParam(required = false) String cleanlinessStatus,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            Contract contract = contractService.getContractById(id);
            Map<String, Object> payload = new HashMap<>();
            if (batteryLevel != null) payload.put("battery", batteryLevel);
            if (damageDescription != null) payload.put("damageDescription", damageDescription);
            if (cleanlinessStatus != null) payload.put("cleanlinessStatus", cleanlinessStatus);
            lifecycleService.recordReturnInspectionAndProcess(id, staff.getUserId(), payload);
            contractService.returnVehicle(id, staff, staff, batteryLevel);
            redirectAttributes.addFlashAttribute("successMessage", "Đã hoàn tất kiểm tra trả xe & quyết toán cho hợp đồng #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/contracts/" + id;
    }

    @GetMapping("/charging")
    public String chargingMonitor(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) String status,
            HttpSession session,
            Model model
    ) {
        User staff = requireStaffOrAdmin(session);
        Integer effectiveStation = stationId != null ? stationId : resolveStaffStationId(staff);
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("selectedStationId", effectiveStation);
        model.addAttribute("statusFilter", status);
        model.addAttribute("overview", chargingWorkflowService.getStaffMonitoringOverview(staff.getUserId(), effectiveStation, status));
        model.addAttribute("legacyQueue", effectiveStation != null ? bookingService.getStaffChargingQueue(staff.getUserId(), status) : List.of());
        return "staff/charging-monitor";
    }

    @PostMapping("/charging/{id}/start")
    public String startCharging(@PathVariable Integer id, HttpSession session, RedirectAttributes redirectAttributes) {
        User staff = requireStaffOrAdmin(session);
        try {
            chargingWorkflowService.startSession(id, staff.getUserId(), Map.of());
            redirectAttributes.addFlashAttribute("successMessage", "Đã bắt đầu phiên sạc #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/charging";
    }

    @PostMapping("/charging/{id}/complete")
    public String completeCharging(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "85") BigDecimal endBatteryPercent,
            @RequestParam(defaultValue = "25") BigDecimal energyConsumedKwh,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("endBatteryPercent", endBatteryPercent);
            payload.put("energyConsumedKwh", energyConsumedKwh);
            chargingWorkflowService.endSession(id, staff.getUserId(), payload);
            redirectAttributes.addFlashAttribute("successMessage", "Đã hoàn tất phiên sạc #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/charging";
    }

    @PostMapping("/charging/{id}/no-show")
    public String markNoShow(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "Khách không đến nhận trụ sạc") String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            chargingWorkflowService.processNoShow(id, staff.getUserId(), reason, null);
            redirectAttributes.addFlashAttribute("successMessage", "Đã đánh dấu No-Show cho #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/charging";
    }

    @PostMapping("/charging/{id}/close-unclosed")
    public String closeUnclosed(@PathVariable Integer id, HttpSession session, RedirectAttributes redirectAttributes) {
        User staff = requireStaffOrAdmin(session);
        try {
            chargingWorkflowService.handleUnclosedSession(id, staff.getUserId(), Map.of());
            redirectAttributes.addFlashAttribute("successMessage", "Đã đóng phiên sạc treo #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/charging";
    }

    @PostMapping("/charging/expire-holds")
    public String expireHolds(RedirectAttributes redirectAttributes) {
        int count = chargingWorkflowService.expireStaleHolds();
        redirectAttributes.addFlashAttribute("successMessage", "Đã giải phóng " + count + " lượt giữ chỗ quá hạn.");
        return "redirect:/staff/charging";
    }

    @GetMapping("/lifecycle")
    public String lifecyclePage(@RequestParam(required = false) Integer stationId, HttpSession session, Model model) {
        User staff = requireStaffOrAdmin(session);
        Integer effectiveStation = stationId != null ? stationId : resolveStaffStationId(staff);
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("selectedStationId", effectiveStation);
        model.addAttribute("vehicles", lifecycleService.listVehiclesLifecycle(staff.getUserId(), effectiveStation));
        model.addAttribute("damages", lifecycleService.searchDamages(Map.of()));
        model.addAttribute("maintenanceOverview", lifecycleService.getMaintenanceOverview(staff.getUserId(), effectiveStation));
        return "staff/lifecycle";
    }

    @PostMapping("/lifecycle/vehicles/{id}/cleaning")
    public String recordCleaning(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "CLEAN") String statusAfter,
            @RequestParam(required = false) String notes,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("statusAfter", statusAfter);
            if (notes != null) payload.put("notes", notes);
            lifecycleService.recordCleaning(id, staff.getUserId(), payload);
            redirectAttributes.addFlashAttribute("successMessage", "Đã ghi nhận vệ sinh xe #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/lifecycle";
    }

    @PostMapping("/lifecycle/vehicles/{id}/damages")
    public String createDamage(
            @PathVariable Integer id,
            @RequestParam String title,
            @RequestParam(defaultValue = "MINOR") String severity,
            @RequestParam(required = false) String description,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("title", title);
            payload.put("severity", severity);
            if (description != null) payload.put("description", description);
            lifecycleService.createDamage(id, staff.getUserId(), payload);
            redirectAttributes.addFlashAttribute("successMessage", "Đã ghi nhận hư hại mới cho xe #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/lifecycle";
    }

    @PostMapping("/lifecycle/damages/{damageId}/repair-start")
    public String startDamageRepair(@PathVariable Integer damageId, HttpSession session, RedirectAttributes redirectAttributes) {
        User staff = requireStaffOrAdmin(session);
        try {
            lifecycleService.startDamageRepair(damageId, staff.getUserId(), Map.of());
            redirectAttributes.addFlashAttribute("successMessage", "Đã bắt đầu sửa chữa hư hại #" + damageId + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/lifecycle";
    }

    @PostMapping("/lifecycle/damages/{damageId}/repair-complete")
    public String completeDamageRepair(@PathVariable Integer damageId, HttpSession session, RedirectAttributes redirectAttributes) {
        User staff = requireStaffOrAdmin(session);
        try {
            lifecycleService.completeDamageRepair(damageId, staff.getUserId(), Map.of());
            redirectAttributes.addFlashAttribute("successMessage", "Đã hoàn tất sửa chữa hư hại #" + damageId + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/lifecycle";
    }

    @GetMapping("/maintenance")
    public String maintenancePage(
            @RequestParam(required = false) String status,
            HttpSession session,
            Model model
    ) {
        User staff = requireStaffOrAdmin(session);
        Integer stationId = resolveStaffStationId(staff);
        model.addAttribute("maintenanceList", stationId != null ? stationStaffService.listMaintenance(staff.getUserId(), status) : List.of());
        model.addAttribute("maintenanceOverview", lifecycleService.getMaintenanceOverview(staff.getUserId(), stationId));
        model.addAttribute("vehicles", lifecycleService.listVehiclesLifecycle(staff.getUserId(), stationId));
        model.addAttribute("statusFilter", status);
        return "staff/maintenance";
    }

    @PostMapping("/maintenance/create")
    public String createMaintenance(
            @RequestParam Integer vehicleId,
            @RequestParam String issueDescription,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            stationStaffService.createMaintenance(staff.getUserId(), vehicleId, issueDescription, LocalDateTime.now());
            redirectAttributes.addFlashAttribute("successMessage", "Đã tạo phiếu bảo trì cho xe #" + vehicleId + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/maintenance";
    }

    @PostMapping("/maintenance/{id}/update")
    public String updateMaintenance(
            @PathVariable Integer id,
            @RequestParam String status,
            @RequestParam(required = false) String remarks,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User staff = requireStaffOrAdmin(session);
        try {
            stationStaffService.updateMaintenance(staff.getUserId(), id, status, remarks);
            redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật phiếu bảo trì #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/staff/maintenance";
    }
}
