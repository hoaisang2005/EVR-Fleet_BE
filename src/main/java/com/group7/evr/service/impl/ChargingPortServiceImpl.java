package com.group7.evr.service.impl;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.ChargingPort;
import com.group7.evr.entity.Station;
import com.group7.evr.enums.BookingStatus;
import com.group7.evr.enums.ChargerType;
import com.group7.evr.enums.ChargingPortStatus;
import com.group7.evr.enums.ConnectorType;
import com.group7.evr.repository.BookingRepository;
import com.group7.evr.repository.ChargingPortRepository;
import com.group7.evr.repository.StationRepository;
import com.group7.evr.service.ChargingPortService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ChargingPortServiceImpl implements ChargingPortService {

    private static final Set<BookingStatus> ACTIVE_BOOKING_STATUSES =
            Set.of(BookingStatus.PENDING, BookingStatus.CONFIRMED, BookingStatus.CHARGING);

    private final ChargingPortRepository chargingPortRepository;
    private final StationRepository stationRepository;
    private final BookingRepository bookingRepository;

    @Override
    public List<ChargingPort> getAllPorts(Integer stationId, String status) {
        List<ChargingPort> ports = stationId != null
                ? chargingPortRepository.findByStationStationId(stationId)
                : chargingPortRepository.findAll();

        if (status != null && !status.isBlank()) {
            ChargingPortStatus parsed = ChargingPortStatus.fromString(status);
            ports = ports.stream().filter(p -> p.getStatus() == parsed).toList();
        }
        return ports;
    }

    @Override
    public List<ChargingPort> getPortsByStation(Integer stationId, String status, String chargerType, String connectorType) {
        List<ChargingPort> ports = chargingPortRepository.findByStationStationId(stationId);
        ChargingPortStatus st = (status != null && !status.isBlank()) ? ChargingPortStatus.fromString(status) : null;
        ChargerType ct = (chargerType != null && !chargerType.isBlank()) ? ChargerType.fromString(chargerType) : null;
        ConnectorType cn = (connectorType != null && !connectorType.isBlank()) ? ConnectorType.fromString(connectorType) : null;

        return ports.stream()
                .filter(p -> st == null || p.getStatus() == st)
                .filter(p -> ct == null || p.getChargerType() == ct)
                .filter(p -> cn == null || p.getConnectorType() == cn)
                .toList();
    }

    @Override
    public ChargingPort getPortById(Integer portId) {
        return chargingPortRepository.findById(portId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trụ sạc #" + portId));
    }

    @Override
    public List<Map<String, Object>> getPortBookedSlots(Integer portId) {
        List<Booking> activeBookings = bookingRepository
                .findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(portId, ACTIVE_BOOKING_STATUSES);

        return activeBookings.stream().map(b -> {
            Map<String, Object> slot = new HashMap<>();
            slot.put("bookingId", b.getBookingId());
            slot.put("startTime", b.getStartTime());
            slot.put("endTime", b.getEndTime());
            slot.put("status", b.getBookingStatus() != null ? b.getBookingStatus().name() : null);
            return slot;
        }).toList();
    }

    @Override
    @Transactional
    public ChargingPort createPort(ChargingPort port, Integer stationId) {
        Integer resolvedStationId = stationId != null
                ? stationId
                : (port.getStation() != null ? port.getStation().getStationId() : null);
        if (resolvedStationId == null) {
            throw new IllegalArgumentException("Vui lòng chọn trạm cho trụ sạc");
        }
        if (port.getPortCode() == null || port.getPortCode().isBlank()) {
            throw new IllegalArgumentException("Mã trụ sạc không được để trống");
        }
        if (chargingPortRepository.existsByStationStationIdAndPortCodeIgnoreCase(resolvedStationId, port.getPortCode().trim())) {
            throw new IllegalStateException("Mã trụ sạc '" + port.getPortCode() + "' đã tồn tại tại trạm này");
        }

        Station station = stationRepository.findById(resolvedStationId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy trạm #" + resolvedStationId));

        port.setStation(station);
        port.setPortCode(port.getPortCode().trim().toUpperCase());
        if (port.getMaxPowerKw() == null || port.getMaxPowerKw().compareTo(BigDecimal.ZERO) <= 0) {
            port.setMaxPowerKw(new BigDecimal("60.00"));
        }
        if (port.getHourlyRate() == null) port.setHourlyRate(new BigDecimal("30000.00"));
        if (port.getPricePerKwh() == null) port.setPricePerKwh(new BigDecimal("3858.00"));
        if (port.getIdleFeePerMinute() == null) port.setIdleFeePerMinute(new BigDecimal("2000.00"));
        if (port.getStatus() == null) port.setStatus(ChargingPortStatus.AVAILABLE);
        port.setCreatedAt(LocalDateTime.now());

        ChargingPort saved = chargingPortRepository.save(port);
        syncStationSlotCounts(resolvedStationId);
        return saved;
    }

    @Override
    @Transactional
    public ChargingPort updatePort(Integer portId, ChargingPort updates) {
        ChargingPort existing = getPortById(portId);
        if (updates.getPortCode() != null && !updates.getPortCode().isBlank()) {
            String normalizedCode = updates.getPortCode().trim().toUpperCase();
            if (!normalizedCode.equalsIgnoreCase(existing.getPortCode())
                    && existing.getStation() != null
                    && chargingPortRepository.existsByStationStationIdAndPortCodeIgnoreCase(
                            existing.getStation().getStationId(), normalizedCode)) {
                throw new IllegalStateException("Mã trụ sạc '" + normalizedCode + "' đã tồn tại tại trạm này");
            }
            existing.setPortCode(normalizedCode);
        }
        if (updates.getChargerType() != null) existing.setChargerType(updates.getChargerType());
        if (updates.getConnectorType() != null) existing.setConnectorType(updates.getConnectorType());
        if (updates.getMaxPowerKw() != null && updates.getMaxPowerKw().compareTo(BigDecimal.ZERO) > 0) {
            existing.setMaxPowerKw(updates.getMaxPowerKw());
        }
        if (updates.getHourlyRate() != null) existing.setHourlyRate(updates.getHourlyRate());
        if (updates.getPricePerKwh() != null) existing.setPricePerKwh(updates.getPricePerKwh());
        if (updates.getIdleFeePerMinute() != null) existing.setIdleFeePerMinute(updates.getIdleFeePerMinute());
        if (updates.getStatus() != null) existing.setStatus(updates.getStatus());

        ChargingPort saved = chargingPortRepository.save(existing);
        if (saved.getStation() != null) {
            syncStationSlotCounts(saved.getStation().getStationId());
        }
        return saved;
    }

    @Override
    @Transactional
    public void deletePort(Integer portId) {
        ChargingPort existing = getPortById(portId);
        List<Booking> activeBookings = bookingRepository
                .findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(portId, ACTIVE_BOOKING_STATUSES);
        if (!activeBookings.isEmpty()) {
            throw new IllegalStateException(
                    "Không thể xóa trụ sạc " + existing.getPortCode() + " vì đang có " + activeBookings.size() + " lịch sạc đang hoạt động"
            );
        }
        Integer stationId = existing.getStation() != null ? existing.getStation().getStationId() : null;
        chargingPortRepository.delete(existing);
        if (stationId != null) {
            syncStationSlotCounts(stationId);
        }
    }

    @Override
    @Transactional
    public void syncStationSlotCounts(Integer stationId) {
        if (stationId == null) return;
        stationRepository.findById(stationId).ifPresent(station -> {
            long total = chargingPortRepository.countByStationStationId(stationId);
            long available = chargingPortRepository.countByStationStationIdAndStatus(stationId, ChargingPortStatus.AVAILABLE);
            station.setTotalSlots((int) total);
            station.setAvailableSlots((int) available);
            stationRepository.save(station);
        });
    }
}
