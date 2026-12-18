package com.group7.evr.controllers;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.entity.*;
import com.group7.evr.enums.ChargerType;
import com.group7.evr.enums.ChargingPortStatus;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.ConnectorType;
import com.group7.evr.enums.PaymentType;
import com.group7.evr.enums.VehicleStatus;
import com.group7.evr.repository.ModelRepository;
import com.group7.evr.repository.PaymentRepository;
import com.group7.evr.service.*;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminMvcController {

    private final AdminService adminService;
    private final UserService userService;
    private final StationService stationService;
    private final VehicleService vehicleService;
    private final ChargingPortService chargingPortService;
    private final ChargingWorkflowService chargingWorkflowService;
    private final ContractService contractService;
    private final ComplaintService complaintService;
    private final BookingService bookingService;
    private final ModelRepository modelRepository;
    private final PaymentRepository paymentRepository;

    private User requireAdmin(HttpSession session) {
        User u = (User) session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        if (u == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
        }
        return userService.getUserById(u.getUserId());
    }

    @GetMapping("/dashboard")
    public String dashboard(HttpSession session, Model model) {
        requireAdmin(session);
        model.addAttribute("summary", adminService.getFleetSummary(null));
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("pendingComplaints", adminService.getComplaintsByStatus("Pending"));
        return "admin/dashboard";
    }

    @GetMapping("/users")
    public String users(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            Model model
    ) {
        model.addAttribute("usersPage", userService.getAllUsers(page, size, role, status));
        model.addAttribute("riskUsers", userService.getRiskUsers());
        model.addAttribute("roleFilter", role);
        model.addAttribute("statusFilter", status);
        return "admin/users";
    }

    @PostMapping("/users/{id}/status")
    public String updateUserStatus(
            @PathVariable Integer id,
            @RequestParam String status,
            @RequestParam(required = false) String reason,
            RedirectAttributes redirectAttributes
    ) {
        userService.updateUserStatus(id, status, reason);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật trạng thái người dùng #" + id + ".");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/verify")
    public String verifyUser(@PathVariable Integer id, HttpSession session, RedirectAttributes redirectAttributes) {
        User admin = requireAdmin(session);
        userService.verifyUser(id, admin);
        redirectAttributes.addFlashAttribute("successMessage", "Đã xác minh tài khoản #" + id + ".");
        return "redirect:/admin/users";
    }

    @GetMapping("/customers")
    public String customers(Model model) {
        model.addAttribute("customers", adminService.getCustomers());
        return "admin/customers";
    }

    @PostMapping("/customers/{id}/flag")
    public String flagCustomer(
            @PathVariable Integer id,
            @RequestParam String reason,
            @RequestParam Integer riskScore,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User admin = requireAdmin(session);
        adminService.flagCustomer(id, admin.getUserId(), reason, riskScore);
        redirectAttributes.addFlashAttribute("successMessage", "Đã gắn cờ rủi ro cho khách hàng #" + id + ".");
        return "redirect:/admin/customers";
    }

    @PostMapping("/customers/{id}/status")
    public String updateCustomerStatus(
            @PathVariable Integer id,
            @RequestParam String status,
            @RequestParam(required = false) String reason,
            RedirectAttributes redirectAttributes
    ) {
        userService.updateUserStatus(id, status, reason);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật trạng thái khách hàng #" + id + ".");
        return "redirect:/admin/customers";
    }

    @GetMapping("/stations")
    public String stations(Model model) {
        model.addAttribute("stations", stationService.getAllStations());
        return "admin/stations";
    }

    @PostMapping("/stations/create")
    public String createStation(
            @RequestParam String name,
            @RequestParam String address,
            @RequestParam(required = false) String contactNumber,
            @RequestParam(defaultValue = "07:00-22:00") String operatingHours,
            @RequestParam(defaultValue = "16.0678") Double latitude,
            @RequestParam(defaultValue = "108.2208") Double longitude,
            RedirectAttributes redirectAttributes
    ) {
        Station s = new Station();
        s.setName(name);
        s.setAddress(address);
        s.setContactNumber(contactNumber);
        s.setOperatingHours(operatingHours);
        s.setLatitude(latitude);
        s.setLongitude(longitude);
        s.setTotalSlots(0);
        s.setAvailableSlots(0);
        stationService.createStation(s);
        redirectAttributes.addFlashAttribute("successMessage", "Đã tạo trạm mới: " + name);
        return "redirect:/admin/stations";
    }

    @PostMapping("/stations/{id}/update")
    public String updateStation(
            @PathVariable Integer id,
            @RequestParam String name,
            @RequestParam String address,
            @RequestParam(required = false) String contactNumber,
            @RequestParam(required = false) String operatingHours,
            RedirectAttributes redirectAttributes
    ) {
        Station updates = new Station();
        updates.setName(name);
        updates.setAddress(address);
        updates.setContactNumber(contactNumber);
        updates.setOperatingHours(operatingHours);
        stationService.updateStation(id, updates);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật trạm #" + id + ".");
        return "redirect:/admin/stations";
    }

    @PostMapping("/stations/{id}/delete")
    public String deleteStation(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            stationService.deleteStation(id);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xóa trạm #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/stations";
    }

    @GetMapping("/vehicles")
    public String vehicles(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            Model model
    ) {
        model.addAttribute("vehiclesPage", vehicleService.getAllVehicles(page, size, status));
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("models", modelRepository.findAll());
        model.addAttribute("statusFilter", status);
        return "admin/vehicles";
    }

    @PostMapping("/vehicles/create")
    public String createVehicle(
            @RequestParam Integer modelId,
            @RequestParam Integer stationId,
            @RequestParam String plateNumber,
            @RequestParam(defaultValue = "100") BigDecimal batteryLevel,
            @RequestParam(defaultValue = "0") BigDecimal mileage,
            RedirectAttributes redirectAttributes
    ) {
        com.group7.evr.entity.Model evModel = new com.group7.evr.entity.Model();
        evModel.setModelId(modelId);
        Station st = new Station();
        st.setStationId(stationId);
        Vehicle v = new Vehicle();
        v.setModel(evModel);
        v.setStation(st);
        v.setPlateNumber(plateNumber);
        v.setBatteryLevel(batteryLevel);
        v.setMileage(mileage);
        v.setStatus(VehicleStatus.AVAILABLE);
        vehicleService.createVehicle(v);
        redirectAttributes.addFlashAttribute("successMessage", "Đã thêm xe " + plateNumber + ".");
        return "redirect:/admin/vehicles";
    }

    @PostMapping("/vehicles/{id}/update")
    public String updateVehicle(
            @PathVariable Integer id,
            @RequestParam String status,
            @RequestParam BigDecimal batteryLevel,
            RedirectAttributes redirectAttributes
    ) {
        Vehicle updates = new Vehicle();
        updates.setStatus(VehicleStatus.valueOf(status.trim().toUpperCase()));
        updates.setBatteryLevel(batteryLevel);
        vehicleService.updateVehicle(id, updates);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật xe #" + id + ".");
        return "redirect:/admin/vehicles";
    }

    @PostMapping("/vehicles/{id}/delete")
    public String deleteVehicle(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            vehicleService.deleteVehicle(id);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xóa xe #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/vehicles";
    }

    @GetMapping("/fleet/dispatch")
    public String dispatchPage(Model model) {
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("vehicles", vehicleService.findVehicles(null, null));
        return "admin/fleet-dispatch";
    }

    @PostMapping("/fleet/dispatch")
    public String doDispatch(
            @RequestParam Integer fromStationId,
            @RequestParam Integer toStationId,
            @RequestParam Integer vehicleId,
            RedirectAttributes redirectAttributes
    ) {
        try {
            adminService.dispatchVehicle(fromStationId, toStationId, vehicleId);
            redirectAttributes.addFlashAttribute("successMessage", "Đã điều phối xe #" + vehicleId + " sang trạm #" + toStationId + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/fleet/dispatch";
    }

    @GetMapping("/charging-ports")
    public String chargingPorts(@RequestParam(required = false) Integer stationId, Model model) {
        model.addAttribute("ports", chargingPortService.getAllPorts(stationId, null));
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("selectedStationId", stationId);
        return "admin/charging-ports";
    }

    @PostMapping("/charging-ports/create")
    public String createChargingPort(
            @RequestParam Integer stationId,
            @RequestParam String portCode,
            @RequestParam String chargerType,
            @RequestParam String connectorType,
            @RequestParam BigDecimal maxPowerKw,
            @RequestParam BigDecimal hourlyRate,
            @RequestParam BigDecimal pricePerKwh,
            @RequestParam BigDecimal idleFeePerMinute,
            RedirectAttributes redirectAttributes
    ) {
        ChargingPort port = new ChargingPort();
        port.setPortCode(portCode);
        port.setChargerType(ChargerType.valueOf(chargerType));
        port.setConnectorType(ConnectorType.valueOf(connectorType));
        port.setMaxPowerKw(maxPowerKw);
        port.setHourlyRate(hourlyRate);
        port.setPricePerKwh(pricePerKwh);
        port.setIdleFeePerMinute(idleFeePerMinute);
        chargingPortService.createPort(port, stationId);
        redirectAttributes.addFlashAttribute("successMessage", "Đã tạo trụ sạc " + portCode + ".");
        return "redirect:/admin/charging-ports";
    }

    @PostMapping("/charging-ports/{id}/update")
    public String updateChargingPort(
            @PathVariable Integer id,
            @RequestParam String status,
            @RequestParam BigDecimal hourlyRate,
            @RequestParam BigDecimal pricePerKwh,
            RedirectAttributes redirectAttributes
    ) {
        ChargingPort updates = new ChargingPort();
        updates.setStatus(ChargingPortStatus.valueOf(status));
        updates.setHourlyRate(hourlyRate);
        updates.setPricePerKwh(pricePerKwh);
        chargingPortService.updatePort(id, updates);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật trụ sạc #" + id + ".");
        return "redirect:/admin/charging-ports";
    }

    @PostMapping("/charging-ports/{id}/delete")
    public String deleteChargingPort(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            chargingPortService.deletePort(id);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xóa trụ sạc #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/charging-ports";
    }

    @GetMapping("/charging-policy")
    public String chargingPolicyPage(Model model) {
        model.addAttribute("policy", chargingWorkflowService.getActivePolicy());
        model.addAttribute("violations", chargingWorkflowService.getViolationOverview());
        model.addAttribute("auditLogs", chargingWorkflowService.getAuditLogs(null, null));
        return "admin/charging-policy";
    }

    @PostMapping("/charging-policy")
    public String updateChargingPolicy(
            @RequestParam Integer slotHoldMinutes,
            @RequestParam Integer lateArrivalGraceMinutes,
            @RequestParam Integer noShowGraceMinutes,
            @RequestParam BigDecimal partialRefundRate,
            @RequestParam Integer violationSuspensionThreshold,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User admin = requireAdmin(session);
        Map<String, Object> updates = new HashMap<>();
        updates.put("slotHoldMinutes", slotHoldMinutes);
        updates.put("lateArrivalGraceMinutes", lateArrivalGraceMinutes);
        updates.put("noShowGraceMinutes", noShowGraceMinutes);
        updates.put("partialRefundRate", partialRefundRate);
        updates.put("violationSuspensionThreshold", violationSuspensionThreshold);
        chargingWorkflowService.updatePolicy(admin.getUserId(), updates);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật chính sách trạm sạc.");
        return "redirect:/admin/charging-policy";
    }

    @PostMapping("/charging/users/{targetUserId}/restriction")
    public String updateCustomerRestriction(
            @PathVariable Integer targetUserId,
            @RequestParam String action,
            @RequestParam(required = false) String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User admin = requireAdmin(session);
        chargingWorkflowService.updateCustomerRestriction(admin.getUserId(), targetUserId, action, reason);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật hạn chế đặt sạc cho user #" + targetUserId + ".");
        return "redirect:/admin/charging-policy";
    }

    @PostMapping("/charging/registrations/{bookingId}/exception-refund")
    public String resolveExceptionRefund(
            @PathVariable Integer bookingId,
            @RequestParam BigDecimal refundAmount,
            @RequestParam String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User admin = requireAdmin(session);
        chargingWorkflowService.adminResolveExceptionRefund(admin.getUserId(), bookingId,
                Map.of("refundAmount", refundAmount, "reason", reason));
        redirectAttributes.addFlashAttribute("successMessage", "Đã xử lý hoàn tiền ngoại lệ cho #" + bookingId + ".");
        return "redirect:/admin/charging-policy";
    }

    @GetMapping("/contracts")
    public String adminContracts(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) String status,
            Model model
    ) {
        model.addAttribute("contractsData", contractService.getAllContractsForAdmin(stationId, status));
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("stationIdFilter", stationId);
        model.addAttribute("statusFilter", status);
        return "admin/contracts";
    }

    @GetMapping("/contracts/{id}")
    public String adminContractDetail(@PathVariable Integer id, Model model) {
        Map<String, Object> details = contractService.getContractFullDetails(id);
        model.addAttribute("details", details);
        model.addAttribute("contract", details.get("contract"));
        return "admin/contract-detail";
    }

    @GetMapping("/staff")
    public String staffList(@RequestParam(required = false) Integer stationId, Model model) {
        model.addAttribute("staffList", userService.getStaff(stationId));
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("selectedStationId", stationId);
        return "admin/staff";
    }

    @PostMapping("/staff/create")
    public String createStaff(
            @RequestParam String name,
            @RequestParam String email,
            @RequestParam(required = false) String phone,
            @RequestParam Integer stationId,
            @RequestParam(defaultValue = "password123") String password,
            RedirectAttributes redirectAttributes
    ) {
        Station st = new Station();
        st.setStationId(stationId);
        User staff = new User();
        staff.setName(name);
        staff.setEmail(email);
        staff.setPhone(phone);
        staff.setStation(st);
        staff.setPasswordHash(password);
        userService.createStaff(staff);
        redirectAttributes.addFlashAttribute("successMessage", "Đã tạo nhân viên " + name + ".");
        return "redirect:/admin/staff";
    }

    @PostMapping("/staff/{id}/update")
    public String updateStaff(
            @PathVariable Integer id,
            @RequestParam String name,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) Integer stationId,
            RedirectAttributes redirectAttributes
    ) {
        User updates = new User();
        updates.setName(name);
        updates.setPhone(phone);
        if (stationId != null) {
            Station st = new Station();
            st.setStationId(stationId);
            updates.setStation(st);
        }
        userService.updateStaff(id, updates);
        redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật nhân viên #" + id + ".");
        return "redirect:/admin/staff";
    }

    @PostMapping("/staff/{id}/delete")
    public String deleteStaff(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        userService.deleteStaff(id);
        redirectAttributes.addFlashAttribute("successMessage", "Đã vô hiệu hóa nhân viên #" + id + ".");
        return "redirect:/admin/staff";
    }

    @PostMapping("/staff/schedule")
    public String createSchedule(
            @RequestParam Integer staffId,
            @RequestParam Integer stationId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime shiftStart,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime shiftEnd,
            @RequestParam String shiftType,
            RedirectAttributes redirectAttributes
    ) {
        try {
            adminService.createStaffSchedule(staffId, stationId, shiftStart, shiftEnd, shiftType);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xếp lịch làm việc cho nhân viên #" + staffId + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/staff";
    }

    @GetMapping("/staff/{id}/performance")
    public String staffPerformance(@PathVariable Integer id, Model model) {
        model.addAttribute("staff", userService.getUserById(id));
        model.addAttribute("performance", adminService.getStaffPerformance(id));
        return "admin/staff-performance";
    }

    @GetMapping("/complaints")
    public String complaints(@RequestParam(required = false) String status, Model model) {
        model.addAttribute("complaints", adminService.getComplaintsByStatus(status));
        model.addAttribute("statusFilter", status);
        return "admin/complaints";
    }

    @PostMapping("/complaints/{id}/respond")
    public String respondComplaint(
            @PathVariable Integer id,
            @RequestParam String response,
            @RequestParam String status,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User admin = requireAdmin(session);
        complaintService.respondToComplaint(id, response, ComplaintStatus.fromString(status), admin);
        redirectAttributes.addFlashAttribute("successMessage", "Đã phản hồi khiếu nại #" + id + ".");
        return "redirect:/admin/complaints";
    }

    @GetMapping("/payments")
    public String payments(@RequestParam(required = false) String paymentType, Model model) {
        List<Payment> list = (paymentType != null && !paymentType.isBlank())
                ? paymentRepository.findByPaymentType(PaymentType.fromString(paymentType))
                : paymentRepository.findAll();
        model.addAttribute("payments", list);
        model.addAttribute("paymentTypeFilter", paymentType);
        return "admin/payments";
    }

    @GetMapping("/reports")
    public String reports(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            Model model
    ) {
        LocalDateTime effectiveTo = to != null ? to : LocalDateTime.now();
        LocalDateTime effectiveFrom = from != null ? from : effectiveTo.minusDays(30);
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("selectedStationId", stationId);
        model.addAttribute("from", effectiveFrom);
        model.addAttribute("to", effectiveTo);
        model.addAttribute("revenueReport", adminService.getRevenueReport(stationId, effectiveFrom, effectiveTo));
        model.addAttribute("chargingReport", bookingService.getChargingRevenueReport(stationId, effectiveFrom, effectiveTo));
        model.addAttribute("utilizationReport", adminService.getUtilizationReport(stationId));
        model.addAttribute("peakReport", adminService.getPeakHoursAnalysis(stationId));
        model.addAttribute("forecastReport", adminService.getDemandForecast(stationId));
        return "admin/reports";
    }
}
