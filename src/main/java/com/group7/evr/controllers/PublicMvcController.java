package com.group7.evr.controllers;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;
import com.group7.evr.entity.Vehicle;
import com.group7.evr.repository.ModelRepository;
import com.group7.evr.service.ChargingPortService;
import com.group7.evr.service.ContractService;
import com.group7.evr.service.StationService;
import com.group7.evr.service.VehicleService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

@Controller
@RequiredArgsConstructor
public class PublicMvcController {

    private final StationService stationService;
    private final VehicleService vehicleService;
    private final ChargingPortService chargingPortService;
    private final ContractService contractService;
    private final ModelRepository modelRepository;

    @GetMapping("/")
    public String landing(Model model) {
        List<Station> stations = stationService.getAllStations();
        List<Vehicle> vehicles = vehicleService.findVehicles(null, null);
        model.addAttribute("stations", stations);
        model.addAttribute("models", modelRepository.findAll());
        model.addAttribute("vehicles", vehicles.stream().limit(6).toList());
        model.addAttribute("totalStations", stations.size());
        model.addAttribute("totalVehicles", vehicles.size());
        model.addAttribute("totalPorts", chargingPortService.getAllPorts(null, null).size());
        return "public/landing";
    }

    @GetMapping("/error/403")
    public String forbidden(Model model) {
        model.addAttribute("errorTitle", "403 - Không có quyền truy cập");
        model.addAttribute("errorMessage", "Tài khoản của bạn không có quyền truy cập trang này.");
        return "error/error";
    }

    @GetMapping("/stations")
    public String stations(
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(defaultValue = "0.05") Double radiusDeg,
            Model model
    ) {
        List<Station> stations = (lat != null && lng != null)
                ? stationService.getNearbyStations(lat, lng, radiusDeg)
                : stationService.getAllStations();
        model.addAttribute("stations", stations);
        model.addAttribute("lat", lat);
        model.addAttribute("lng", lng);
        model.addAttribute("radiusDeg", radiusDeg);
        model.addAttribute("isNearbySearch", lat != null && lng != null);
        return "public/stations";
    }

    @GetMapping("/stations/{id}/ports")
    public String stationPorts(
            @PathVariable Integer id,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String chargerType,
            @RequestParam(required = false) String connectorType,
            Model model
    ) {
        Station station = stationService.getAllStations().stream()
                .filter(s -> s.getStationId().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trạm #" + id));
        model.addAttribute("station", station);
        model.addAttribute("ports", chargingPortService.getPortsByStation(id, status, chargerType, connectorType));
        model.addAttribute("statusFilter", status);
        model.addAttribute("chargerTypeFilter", chargerType);
        model.addAttribute("connectorTypeFilter", connectorType);
        return "public/station-ports";
    }

    @GetMapping("/vehicles")
    public String vehicles(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) Integer modelId,
            @RequestParam(required = false) BigDecimal minBattery,
            Model model
    ) {
        List<Vehicle> list;
        if (stationId != null) {
            list = vehicleService.getAvailableVehicles(stationId);
            if (minBattery != null) {
                list = list.stream()
                        .filter(v -> v.getBatteryLevel() != null && v.getBatteryLevel().compareTo(minBattery) >= 0)
                        .toList();
            }
            if (modelId != null) {
                list = list.stream()
                        .filter(v -> v.getModel() != null && modelId.equals(v.getModel().getModelId()))
                        .toList();
            }
        } else {
            list = vehicleService.findVehicles(modelId, minBattery);
        }
        model.addAttribute("vehicles", list);
        model.addAttribute("stations", stationService.getAllStations());
        model.addAttribute("models", modelRepository.findAll());
        model.addAttribute("stationId", stationId);
        model.addAttribute("modelId", modelId);
        model.addAttribute("minBattery", minBattery);
        return "public/vehicles";
    }

    @GetMapping("/vehicles/{id}")
    public String vehicleDetail(@PathVariable Integer id, Model model) {
        model.addAttribute("vehicle", vehicleService.getVehicleById(id));
        model.addAttribute("conditionSummary", vehicleService.getVehicleConditionSummary(id));
        model.addAttribute("bookedSlots", contractService.getVehicleBookedSlots(id));
        return "public/vehicle-detail";
    }

    @PostMapping("/vehicles/{id}/report")
    public String reportVehicleIssue(
            @PathVariable Integer id,
            @RequestParam String issueCategory,
            @RequestParam String priority,
            @RequestParam String description,
            @RequestParam(required = false) MultipartFile[] photos,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        User currentUser = (User) session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY);
        if (currentUser == null) {
            return "redirect:/login";
        }
        vehicleService.reportVehicleIssue(id, currentUser.getUserId(), issueCategory, priority, description, photos);
        redirectAttributes.addFlashAttribute("successMessage", "Đã gửi báo cáo sự cố xe thành công.");
        return "redirect:/vehicles/" + id;
    }
}
