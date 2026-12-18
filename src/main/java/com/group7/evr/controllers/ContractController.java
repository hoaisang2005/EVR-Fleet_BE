package com.group7.evr.controllers;

import com.group7.evr.entity.Contract;
import com.group7.evr.entity.User;
import com.group7.evr.entity.VehicleConditionReport;
import com.group7.evr.service.ContractService;
import com.group7.evr.service.StationStaffService;
import com.group7.evr.service.UserService;
import com.group7.evr.service.VehicleLifecycleService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * REST Controller for Direct Vehicle Rental Contracts (no intermediate vehicle booking).
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ContractController {
    private final ContractService contractService;
    private final StationStaffService stationStaffService;
    private final UserService userService;
    private final VehicleLifecycleService vehicleLifecycleService;

    private void assertContractAccess(HttpServletRequest request, Contract contract) {
        if (request == null || contract == null) return;
        Object authUserId = request.getAttribute("authenticatedUserId");
        Object authRole = request.getAttribute("authenticatedUserRole");
        if (authUserId == null || authRole == null) return;
        String role = authRole.toString().toUpperCase();
        if ("ADMIN".equals(role) || "STAFF".equals(role)) return;
        Integer ownerId = contract.getUser() != null ? contract.getUser().getUserId() : null;
        if (ownerId == null || !ownerId.toString().equals(authUserId.toString())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập hợp đồng này.");
        }
    }

    @PostMapping("/contracts")
    public ResponseEntity<Contract> createContract(
            @RequestBody Contract contract,
            @RequestParam Integer userId,
            @RequestParam(required = false) String depositMethod) {
        User user = userService.getUserById(userId);
        return ResponseEntity.ok(contractService.createContract(contract, user, depositMethod));
    }

    @GetMapping("/contracts/{id}")
    public ResponseEntity<Contract> getContractById(@PathVariable Integer id, HttpServletRequest request) {
        Contract contract = contractService.getContractById(id);
        assertContractAccess(request, contract);
        return ResponseEntity.ok(contract);
    }

    @GetMapping("/contracts/{id}/details")
    public ResponseEntity<Map<String, Object>> getContractFullDetails(@PathVariable Integer id, HttpServletRequest request) {
        Map<String, Object> details = contractService.getContractFullDetails(id);
        Object c = details.get("contract");
        if (c instanceof Contract contract) {
            assertContractAccess(request, contract);
        }
        return ResponseEntity.ok(details);
    }

    @GetMapping("/contracts/{id}/lifecycle")
    public ResponseEntity<Map<String, Object>> getContractLifecycle(@PathVariable Integer id, HttpServletRequest request) {
        Contract contract = contractService.getContractById(id);
        assertContractAccess(request, contract);
        return ResponseEntity.ok(vehicleLifecycleService.getContractLifecycleForViewer(id));
    }

    @GetMapping("/contracts/vehicle/{vehicleId}/booked-slots")
    public ResponseEntity<List<Map<String, Object>>> getVehicleBookedSlots(@PathVariable Integer vehicleId) {
        return ResponseEntity.ok(contractService.getVehicleBookedSlots(vehicleId));
    }

    @PutMapping("/contracts/{id}/checkin")
    public ResponseEntity<Contract> checkInContract(
            @PathVariable Integer id,
            @RequestParam Integer userId,
            @RequestBody(required = false) User staffBody) {
        User actor = userService.getUserById(userId);
        User staff = staffBody != null && staffBody.getUserId() != null
                ? userService.getUserById(staffBody.getUserId())
                : actor;
        return ResponseEntity.ok(contractService.checkInContract(id, actor, staff));
    }

    @PutMapping("/contracts/{id}/return")
    public ResponseEntity<Contract> returnVehicle(
            @PathVariable Integer id,
            @RequestParam Integer userId,
            @RequestBody(required = false) Map<String, Object> returnData) {
        User actor = userService.getUserById(userId);
        Double batteryLevel = returnData != null && returnData.get("batteryLevel") != null
                ? ((Number) returnData.get("batteryLevel")).doubleValue()
                : null;
        return ResponseEntity.ok(contractService.returnVehicle(id, actor, actor, batteryLevel));
    }

    @GetMapping("/contracts/user")
    public ResponseEntity<List<Contract>> getUserContracts(@RequestParam Integer userId) {
        return ResponseEntity.ok(contractService.getUserContracts(userId));
    }

    @GetMapping("/contracts/user/{userId}")
    public ResponseEntity<Map<String, Object>> getUserContractsAdvanced(
            @PathVariable Integer userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(contractService.getUserContractsWithFilters(userId, status, fromDate, toDate, page, size));
    }

    @PutMapping("/contracts/{id}")
    public ResponseEntity<Contract> modifyContract(
            @PathVariable Integer id,
            @RequestParam Integer userId,
            @RequestBody Contract updates,
            HttpServletRequest request) {
        assertContractAccess(request, contractService.getContractById(id));
        User actor = userService.getUserById(userId);
        return ResponseEntity.ok(contractService.modifyContract(id, updates, actor));
    }

    @DeleteMapping("/contracts/{id}")
    public ResponseEntity<Contract> cancelContract(
            @PathVariable Integer id,
            @RequestParam Integer userId,
            HttpServletRequest request) {
        assertContractAccess(request, contractService.getContractById(id));
        User actor = userService.getUserById(userId);
        return ResponseEntity.ok(contractService.cancelContract(id, actor));
    }

    @PutMapping("/contracts/{id}/deny")
    public ResponseEntity<Contract> denyContract(
            @PathVariable Integer id,
            @RequestParam Integer staffId,
            @RequestBody(required = false) Map<String, String> request) {
        User staff = userService.getUserById(staffId);
        String reason = request != null ? request.get("reason") : null;
        return ResponseEntity.ok(contractService.denyContract(id, staff, reason));
    }

    @PostMapping("/contracts/{id}/settlement")
    public ResponseEntity<Map<String, Object>> settleContract(
            @PathVariable Integer id,
            @RequestParam Integer userId,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        assertContractAccess(request, contractService.getContractById(id));
        User actor = userService.getUserById(userId);
        String paymentMethod = body != null && body.get("paymentMethod") != null ? body.get("paymentMethod").toString() : null;
        boolean applyDeposit = body == null || !body.containsKey("applyDeposit")
                || Boolean.parseBoolean(String.valueOf(body.get("applyDeposit")));
        return ResponseEntity.ok(contractService.settleContract(id, actor, paymentMethod, applyDeposit));
    }

    @PostMapping("/contracts/{id}/return-inspection")
    public ResponseEntity<VehicleConditionReport> uploadReturnInspection(
            @PathVariable Integer id,
            @RequestParam Integer userId,
            @RequestParam(required = false) BigDecimal batteryLevel,
            @RequestParam(required = false) String damageDescription,
            @RequestParam(value = "photos", required = false) MultipartFile[] photos) throws IOException {
        Contract contract = contractService.getContractById(id);
        if (contract.getVehicle() == null || contract.getVehicle().getVehicleId() == null) {
            throw new IllegalStateException("Hợp đồng không có xe để lập biên bản kiểm tra trả xe");
        }
        BigDecimal resolvedBattery = batteryLevel != null
                ? batteryLevel
                : (contract.getVehicle().getBatteryLevel() != null ? contract.getVehicle().getBatteryLevel() : BigDecimal.ZERO);
        VehicleConditionReport report = stationStaffService.createHandoverReport(
                userId,
                id,
                contract.getVehicle().getVehicleId(),
                resolvedBattery,
                damageDescription,
                photos,
                "POST_RENTAL"
        );
        return ResponseEntity.ok(report);
    }

    // Staff queues & contract management
    @GetMapping("/staff/contracts/checkin-queue")
    public ResponseEntity<List<Contract>> getCheckInQueue(@RequestParam Integer staffId) {
        return ResponseEntity.ok(contractService.getCheckInQueue(staffId));
    }

    @GetMapping("/staff/contracts/return-queue")
    public ResponseEntity<List<Contract>> getReturnQueue(@RequestParam Integer staffId) {
        return ResponseEntity.ok(contractService.getReturnQueue(staffId));
    }

    @GetMapping("/staff/contracts")
    public ResponseEntity<Map<String, Object>> getStaffContracts(@RequestParam Integer staffId) {
        return ResponseEntity.ok(contractService.getStaffContractsWithDetails(staffId));
    }

    @GetMapping("/staff/contracts/{contractId}")
    public ResponseEntity<Map<String, Object>> getStaffContractDetails(@PathVariable Integer contractId) {
        return ResponseEntity.ok(contractService.getContractFullDetails(contractId));
    }

    // Admin global contract oversight
    @GetMapping("/admin/contracts")
    public ResponseEntity<Map<String, Object>> getAdminContracts(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(contractService.getAllContractsForAdmin(stationId, status));
    }

    @GetMapping("/admin/contracts/{contractId}")
    public ResponseEntity<Map<String, Object>> getAdminContractDetails(@PathVariable Integer contractId) {
        return ResponseEntity.ok(contractService.getContractFullDetails(contractId));
    }

    // Customer analytics (combines vehicle contracts + charging bookings)
    @GetMapping("/analytics/user")
    public ResponseEntity<Map<String, Object>> getAnalytics(@RequestParam Integer userId) {
        return ResponseEntity.ok(contractService.getUserAnalytics(userId));
    }

    @GetMapping("/analytics/user/advanced")
    public ResponseEntity<Map<String, Object>> getAdvancedAnalytics(@RequestParam Integer userId) {
        return ResponseEntity.ok(contractService.getAdvancedUserAnalytics(userId));
    }
}
