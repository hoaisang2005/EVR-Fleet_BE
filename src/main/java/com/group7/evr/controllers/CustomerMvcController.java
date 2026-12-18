package com.group7.evr.controllers;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.entity.*;
import com.group7.evr.enums.FeedbackCategory;
import com.group7.evr.service.*;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.sql.Date;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class CustomerMvcController {

    private final UserService userService;
    private final StationService stationService;
    private final VehicleService vehicleService;
    private final ContractService contractService;
    private final BookingService bookingService;
    private final FeedbackService feedbackService;
    private final ComplaintService complaintService;
    private final VehicleLifecycleService lifecycleService;

    private User requireSessionUser(HttpSession session) {
        User u = (User) session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        if (u == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
        }
        return userService.getUserById(u.getUserId());
    }

    private void assertContractAccess(User currentUser, Contract contract) {
        if (currentUser == null || contract == null) return;
        String role = currentUser.getRole() != null ? currentUser.getRole().name() : "";
        if ("ADMIN".equals(role) || "STAFF".equals(role)) return;
        Integer ownerId = contract.getUser() != null ? contract.getUser().getUserId() : null;
        if (ownerId == null || !ownerId.equals(currentUser.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập hợp đồng này.");
        }
    }

    @GetMapping("/dashboard")
    public String dashboard(HttpSession session, Model model) {
        User user = requireSessionUser(session);
        List<Contract> contracts = contractService.getUserContracts(user.getUserId());
        List<Booking> bookings = bookingService.getUserBookings(user.getUserId());
        model.addAttribute("user", user);
        model.addAttribute("analytics", contractService.getUserAnalytics(user.getUserId()));
        model.addAttribute("recentContracts", contracts.stream().limit(5).toList());
        model.addAttribute("recentBookings", bookings.stream().limit(5).toList());
        return "customer/dashboard";
    }

    @GetMapping("/profile")
    public String profile(HttpSession session, Model model) {
        User user = requireSessionUser(session);
        session.setAttribute(SessionAuthInterceptor.SESSION_USER_KEY, user);
        model.addAttribute("user", user);
        return "customer/profile";
    }

    @GetMapping("/profile/edit")
    public String editProfilePage(HttpSession session, Model model) {
        model.addAttribute("user", requireSessionUser(session));
        return "customer/profile-edit";
    }

    @PostMapping("/profile/edit")
    public String updateProfile(
            @RequestParam String name,
            @RequestParam String email,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String address,
            @RequestParam(required = false) String dateOfBirth,
            @RequestParam(value = "personalIdImageFile", required = false) MultipartFile personalIdFile,
            @RequestParam(value = "licenseImageFile", required = false) MultipartFile licenseFile,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) throws IOException {
        User currentUser = requireSessionUser(session);
        User updates = new User();
        updates.setName(name);
        updates.setEmail(email);
        updates.setPhone(phone);
        updates.setAddress(address);
        if (dateOfBirth != null && !dateOfBirth.isBlank()) {
            updates.setDateOfBirth(Date.valueOf(dateOfBirth));
        }
        if (personalIdFile != null && !personalIdFile.isEmpty()) {
            updates.setPersonalIdImage(toDataUri(personalIdFile));
        }
        if (licenseFile != null && !licenseFile.isEmpty()) {
            updates.setLicenseImage(toDataUri(licenseFile));
        }
        User updated = userService.updateUser(currentUser.getUserId(), updates);
        session.setAttribute(SessionAuthInterceptor.SESSION_USER_KEY, updated);
        redirectAttributes.addFlashAttribute("successMessage", "Cập nhật hồ sơ thành công.");
        return "redirect:/profile";
    }

    private String toDataUri(MultipartFile file) throws IOException {
        String contentType = file.getContentType() != null ? file.getContentType() : "image/jpeg";
        return "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(file.getBytes());
    }

    @GetMapping("/profile/password")
    public String changePasswordPage() {
        return "customer/change-password";
    }

    @PostMapping("/profile/password")
    public String doChangePassword(
            @RequestParam String currentPassword,
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mật khẩu mới và xác nhận mật khẩu không khớp.");
            return "redirect:/profile/password";
        }
        User user = requireSessionUser(session);
        try {
            userService.changePassword(user.getUserId(), currentPassword, newPassword);
            redirectAttributes.addFlashAttribute("successMessage", "Đổi mật khẩu thành công.");
            return "redirect:/profile";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/profile/password";
        }
    }

    @GetMapping("/contracts")
    public String contractsList(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpSession session,
            Model model
    ) {
        User user = requireSessionUser(session);
        Map<String, Object> result = contractService.getUserContractsWithFilters(user.getUserId(), status, null, null, page, size);
        model.addAttribute("contractsPage", result);
        model.addAttribute("statusFilter", status);
        return "customer/contracts";
    }

    @GetMapping("/contracts/create")
    public String createContractPage(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) Integer vehicleId,
            Model model
    ) {
        List<Station> stations = stationService.getAllStations();
        Integer selectedStationId = stationId != null ? stationId : (stations.isEmpty() ? null : stations.get(0).getStationId());
        List<Vehicle> vehicles = selectedStationId != null
                ? vehicleService.getAvailableVehicles(selectedStationId)
                : vehicleService.findVehicles(null, null);
        model.addAttribute("stations", stations);
        model.addAttribute("vehicles", vehicles);
        model.addAttribute("selectedStationId", selectedStationId);
        model.addAttribute("selectedVehicleId", vehicleId);
        return "customer/contract-create";
    }

    @PostMapping("/contracts/create")
    public String doCreateContract(
            @RequestParam Integer stationId,
            @RequestParam Integer vehicleId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime,
            @RequestParam(defaultValue = "VIETQR") String depositMethod,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            Station s = new Station();
            s.setStationId(stationId);
            Vehicle v = new Vehicle();
            v.setVehicleId(vehicleId);
            Contract req = new Contract();
            req.setStation(s);
            req.setVehicle(v);
            req.setStartTime(startTime);
            req.setEndTime(endTime);

            Contract created = contractService.createContract(req, user, depositMethod);
            redirectAttributes.addFlashAttribute("successMessage", "Tạo hợp đồng thuê xe #" + created.getContractId() + " thành công!");
            return "redirect:/contracts/" + created.getContractId();
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/contracts/create?stationId=" + stationId + "&vehicleId=" + vehicleId;
        }
    }

    @GetMapping("/contracts/{id}")
    public String contractDetail(@PathVariable Integer id, HttpSession session, Model model) {
        User user = requireSessionUser(session);
        Map<String, Object> details = contractService.getContractFullDetails(id);
        Contract contract = (Contract) details.get("contract");
        assertContractAccess(user, contract);
        model.addAttribute("details", details);
        model.addAttribute("contract", contract);
        model.addAttribute("lifecycle", lifecycleService.getContractLifecycleForViewer(id));
        return "customer/contract-detail";
    }

    @PostMapping("/contracts/{id}/modify")
    public String modifyContract(
            @PathVariable Integer id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        Contract existing = contractService.getContractById(id);
        assertContractAccess(user, existing);
        try {
            Contract updates = new Contract();
            updates.setEndTime(endTime);
            contractService.modifyContract(id, updates, user);
            redirectAttributes.addFlashAttribute("successMessage", "Đã gia hạn/cập nhật hợp đồng.");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/contracts/" + id;
    }

    @PostMapping("/contracts/{id}/cancel")
    public String cancelContract(@PathVariable Integer id, HttpSession session, RedirectAttributes redirectAttributes) {
        User user = requireSessionUser(session);
        Contract existing = contractService.getContractById(id);
        assertContractAccess(user, existing);
        try {
            contractService.cancelContract(id, user);
            redirectAttributes.addFlashAttribute("successMessage", "Đã hủy hợp đồng #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/contracts/" + id;
    }

    @PostMapping("/contracts/{id}/settle")
    public String settleContract(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "E_WALLET") String paymentMethod,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        Contract existing = contractService.getContractById(id);
        assertContractAccess(user, existing);
        try {
            contractService.settleContract(id, user, paymentMethod);
            redirectAttributes.addFlashAttribute("successMessage", "Quyết toán hợp đồng thành công.");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/contracts/" + id;
    }

    @GetMapping("/analytics")
    public String analytics(HttpSession session, Model model) {
        User user = requireSessionUser(session);
        model.addAttribute("basicAnalytics", contractService.getUserAnalytics(user.getUserId()));
        model.addAttribute("advancedAnalytics", contractService.getAdvancedUserAnalytics(user.getUserId()));
        return "customer/analytics";
    }

    @GetMapping("/feedback")
    public String feedbackPage(HttpSession session, Model model) {
        User user = requireSessionUser(session);
        model.addAttribute("contracts", contractService.getUserContracts(user.getUserId()));
        model.addAttribute("reviews", feedbackService.getUserFeedback(user.getUserId()));
        model.addAttribute("complaints", complaintService.getUserComplaints(user.getUserId()));
        return "customer/feedback";
    }

    @PostMapping("/feedback/review")
    public String submitReview(
            @RequestParam Integer contractId,
            @RequestParam String category,
            @RequestParam Integer stars,
            @RequestParam String comment,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            Contract c = new Contract();
            c.setContractId(contractId);
            Feedback fb = new Feedback();
            fb.setContract(c);
            fb.setCategory(FeedbackCategory.valueOf(category.trim().toUpperCase()));
            fb.setStars(stars);
            fb.setComment(comment);
            feedbackService.createFeedback(fb, user);
            redirectAttributes.addFlashAttribute("successMessage", "Cảm ơn bạn đã gửi đánh giá!");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/feedback";
    }

    @PostMapping("/feedback/complaint")
    public String submitComplaint(
            @RequestParam Integer contractId,
            @RequestParam String comment,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            Contract c = new Contract();
            c.setContractId(contractId);
            Feedback fb = new Feedback();
            fb.setContract(c);
            fb.setComment(comment);
            complaintService.createComplaint(fb, user);
            redirectAttributes.addFlashAttribute("successMessage", "Đã ghi nhận khiếu nại. Admin sẽ phản hồi sớm nhất.");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/feedback";
    }
}
