package com.group7.evr.service;

import com.group7.evr.entity.ChargingPort;

import java.util.List;
import java.util.Map;

public interface ChargingPortService {
    List<ChargingPort> getAllPorts(Integer stationId, String status);
    List<ChargingPort> getPortsByStation(Integer stationId, String status, String chargerType, String connectorType);
    ChargingPort getPortById(Integer portId);
    List<Map<String, Object>> getPortBookedSlots(Integer portId);
    ChargingPort createPort(ChargingPort port, Integer stationId);
    ChargingPort updatePort(Integer portId, ChargingPort updates);
    void deletePort(Integer portId);
    void syncStationSlotCounts(Integer stationId);
}
