package com.group7.evr.controllers;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.entity.Booking;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;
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
@RequestMapping("/charging")
@RequiredArgsConstructor
public class ChargingMvcController {

    private final ChargingWorkflowService chargingWorkflowService;
    private final BookingService bookingService;
    private final StationService stationService;
    private final ChargingPortService chargingPortService;
    private final UserService userService;

    private User requireSessionUser(HttpSession session) {
        User u = (User) session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        if (u == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
        }
        return userService.getUserById(u.getUserId());
    }

    @GetMapping
    public String chargingHistory(HttpSession session, Model model) {
        User user = requireSessionUser(session);
        model.addAttribute("history", chargingWorkflowService.getCustomerChargingHistory(user.getUserId()));
        model.addAttribute("bookings", bookingService.getUserBookings(user.getUserId()));
        return "customer/charging-history";
    }

    @GetMapping("/create")
    public String createChargingPage(
            @RequestParam(required = false) Integer stationId,
            HttpSession session,
            Model model
    ) {
        User user = requireSessionUser(session);
        List<Station> stations = stationService.getAllStations();
        Integer selectedStationId = stationId != null ? stationId : (stations.isEmpty() ? null : stations.get(0).getStationId());
        model.addAttribute("stations", stations);
        model.addAttribute("selectedStationId", selectedStationId);
        model.addAttribute("ports", selectedStationId != null
                ? chargingPortService.getPortsByStation(selectedStationId, null, null, null)
                : chargingPortService.getAllPorts(null, null));
        model.addAttribute("policy", chargingWorkflowService.getActivePolicy());
        model.addAttribute("eligibleData", chargingWorkflowService.getEligibleVehiclesForCustomer(user.getUserId()));
        return "customer/charging-create";
    }

    @PostMapping("/estimate")
    public String estimateCharging(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) Integer contractId,
            @RequestParam Integer portId,
            @RequestParam(defaultValue = "20") BigDecimal currentBatteryPercent,
            @RequestParam(defaultValue = "85") BigDecimal targetBatteryPercent,
            @RequestParam(defaultValue = "60") Integer durationMinutes,
            HttpSession session,
            Model model
    ) {
        User user = requireSessionUser(session);
        List<Station> stations = stationService.getAllStations();
        Integer selectedStationId = stationId != null ? stationId : (stations.isEmpty() ? null : stations.get(0).getStationId());
        model.addAttribute("stations", stations);
        model.addAttribute("selectedStationId", selectedStationId);
        model.addAttribute("ports", selectedStationId != null
                ? chargingPortService.getPortsByStation(selectedStationId, null, null, null)
                : chargingPortService.getAllPorts(null, null));
        model.addAttribute("policy", chargingWorkflowService.getActivePolicy());
        model.addAttribute("eligibleData", chargingWorkflowService.getEligibleVehiclesForCustomer(user.getUserId()));

        try {
            Map<String, Object> estimate = chargingWorkflowService.estimateCharging(
                    user.getUserId(), contractId, portId, currentBatteryPercent, targetBatteryPercent, durationMinutes);
            model.addAttribute("estimate", estimate);
        } catch (RuntimeException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
        }
        model.addAttribute("estPortId", portId);
        model.addAttribute("estContractId", contractId);
        model.addAttribute("estCurrentBattery", currentBatteryPercent);
        model.addAttribute("estTargetBattery", targetBatteryPercent);
        model.addAttribute("estDuration", durationMinutes);
        return "customer/charging-create";
    }

    @PostMapping("/create")
    public String doCreateCharging(
            @RequestParam Integer stationId,
            @RequestParam Integer portId,
            @RequestParam(required = false) Integer contractId,
            @RequestParam(required = false) String vehiclePlate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime,
            @RequestParam(required = false) BigDecimal currentBatteryPercent,
            @RequestParam(required = false) BigDecimal targetBatteryPercent,
            @RequestParam(required = false) String notes,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            if (contractId != null) {
                Map<String, Object> payload = new HashMap<>();
                payload.put("stationId", stationId);
                payload.put("portId", portId);
                payload.put("contractId", contractId);
                payload.put("startTime", startTime.toString());
                payload.put("endTime", endTime.toString());
                if (currentBatteryPercent != null) payload.put("currentBatteryPercent", currentBatteryPercent);
                if (targetBatteryPercent != null) payload.put("targetBatteryPercent", targetBatteryPercent);
                if (notes != null) payload.put("notes", notes);
                Map<String, Object> res = chargingWorkflowService.createRegistration(user.getUserId(), payload);
                Object bookingObj = res.get("booking");
                Integer bookingId = bookingObj instanceof Booking b ? b.getBookingId() : Integer.valueOf(res.get("bookingId").toString());
                redirectAttributes.addFlashAttribute("successMessage", "Đã tạo đăng ký sạc #" + bookingId + ".");
                return "redirect:/charging/" + bookingId;
            } else {
                Booking created = bookingService.createChargingBooking(
                        user.getUserId(), stationId, portId, null,
                        vehiclePlate != null && !vehiclePlate.isBlank() ? vehiclePlate : "EV-PERSONAL",
                        startTime, endTime, notes
                );
                redirectAttributes.addFlashAttribute("successMessage", "Đã đặt lịch sạc #" + created.getBookingId() + ".");
                return "redirect:/charging/" + created.getBookingId();
            }
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/charging/create?stationId=" + stationId;
        }
    }

    @GetMapping("/{id}")
    public String chargingDetail(@PathVariable Integer id, HttpSession session, Model model) {
        User user = requireSessionUser(session);
        String role = user.getRole() != null ? user.getRole().name() : "CUSTOMER";
        model.addAttribute("detail", chargingWorkflowService.getRegistrationDetail(id, user.getUserId(), role));
        model.addAttribute("policy", chargingWorkflowService.getActivePolicy());
        return "customer/charging-detail";
    }

    @PostMapping("/{id}/pay")
    public String payRegistration(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "E_WALLET") String paymentMethod,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            chargingWorkflowService.processDemoPayment(id, user.getUserId(), Map.of("paymentMethod", paymentMethod));
            redirectAttributes.addFlashAttribute("successMessage", "Thanh toán/giữ chỗ thành công!");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/charging/" + id;
    }

    @PostMapping("/{id}/check-in")
    public String checkIn(
            @PathVariable Integer id,
            @RequestParam(required = false) String qrCode,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("bookingId", id);
            if (qrCode != null && !qrCode.isBlank()) payload.put("qrCode", qrCode);
            chargingWorkflowService.checkIn(user.getUserId(), payload);
            redirectAttributes.addFlashAttribute("successMessage", "Check-in trạm sạc thành công!");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/charging/" + id;
    }

    @PostMapping("/{id}/start")
    public String startSession(
            @PathVariable Integer id,
            @RequestParam(required = false) BigDecimal startBatteryPercent,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            Map<String, Object> payload = new HashMap<>();
            if (startBatteryPercent != null) payload.put("startBatteryPercent", startBatteryPercent);
            chargingWorkflowService.startSession(id, user.getUserId(), payload);
            redirectAttributes.addFlashAttribute("successMessage", "Phiên sạc đã bắt đầu!");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/charging/" + id;
    }

    @PostMapping("/{id}/extend")
    public String extendSession(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "30") Integer additionalMinutes,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            chargingWorkflowService.extendSession(id, user.getUserId(), additionalMinutes);
            redirectAttributes.addFlashAttribute("successMessage", "Đã gia hạn thêm " + additionalMinutes + " phút.");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/charging/" + id;
    }

    @PostMapping("/{id}/end")
    public String endSession(
            @PathVariable Integer id,
            @RequestParam(required = false) BigDecimal endBatteryPercent,
            @RequestParam(required = false) BigDecimal energyConsumedKwh,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            Map<String, Object> payload = new HashMap<>();
            if (endBatteryPercent != null) payload.put("endBatteryPercent", endBatteryPercent);
            if (energyConsumedKwh != null) payload.put("energyConsumedKwh", energyConsumedKwh);
            chargingWorkflowService.endSession(id, user.getUserId(), payload);
            redirectAttributes.addFlashAttribute("successMessage", "Đã kết thúc phiên sạc và đối soát chi phí.");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/charging/" + id;
    }

    @PostMapping("/{id}/cancel")
    public String cancelRegistration(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "Khách hàng hủy lịch") String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User user = requireSessionUser(session);
        try {
            chargingWorkflowService.cancelRegistration(id, user.getUserId(), reason);
            redirectAttributes.addFlashAttribute("successMessage", "Đã hủy đăng ký sạc #" + id + ".");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/charging/" + id;
    }
}
