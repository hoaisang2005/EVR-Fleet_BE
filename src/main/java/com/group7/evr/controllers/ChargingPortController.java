package com.group7.evr.controllers;

import com.group7.evr.entity.ChargingPort;
import com.group7.evr.service.ChargingPortService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChargingPortController {
    private final ChargingPortService chargingPortService;

    @GetMapping("/charging-ports")
    public ResponseEntity<List<ChargingPort>> getAllPorts(
            @RequestParam(required = false) Integer stationId,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(chargingPortService.getAllPorts(stationId, status));
    }

    @GetMapping("/stations/{stationId}/charging-ports")
    public ResponseEntity<List<ChargingPort>> getStationPorts(
            @PathVariable Integer stationId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String chargerType,
            @RequestParam(required = false) String connectorType) {
        return ResponseEntity.ok(chargingPortService.getPortsByStation(stationId, status, chargerType, connectorType));
    }

    @GetMapping("/charging-ports/{portId}")
    public ResponseEntity<ChargingPort> getPortById(@PathVariable Integer portId) {
        return ResponseEntity.ok(chargingPortService.getPortById(portId));
    }

    @GetMapping("/charging-ports/{portId}/booked-slots")
    public ResponseEntity<List<Map<String, Object>>> getPortBookedSlots(@PathVariable Integer portId) {
        return ResponseEntity.ok(chargingPortService.getPortBookedSlots(portId));
    }

    @PostMapping("/charging-ports")
    public ResponseEntity<ChargingPort> createPort(
            @RequestBody ChargingPort port,
            @RequestParam(required = false) Integer stationId) {
        return ResponseEntity.ok(chargingPortService.createPort(port, stationId));
    }

    @PutMapping("/charging-ports/{portId}")
    public ResponseEntity<ChargingPort> updatePort(
            @PathVariable Integer portId,
            @RequestBody ChargingPort updates) {
        return ResponseEntity.ok(chargingPortService.updatePort(portId, updates));
    }

    @DeleteMapping("/charging-ports/{portId}")
    public ResponseEntity<Map<String, String>> deletePort(@PathVariable Integer portId) {
        chargingPortService.deletePort(portId);
        return ResponseEntity.ok(Map.of("message", "Đã xóa trụ sạc #" + portId));
    }
}
