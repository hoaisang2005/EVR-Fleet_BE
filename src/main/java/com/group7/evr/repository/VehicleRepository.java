package com.group7.evr.repository;

import com.group7.evr.entity.Vehicle;
import com.group7.evr.enums.ContractStatus;
import com.group7.evr.enums.VehicleStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface VehicleRepository extends JpaRepository<Vehicle, Integer> {
    List<Vehicle> findByStationStationIdAndStatus(Integer stationId, VehicleStatus status);
    List<Vehicle> findByStationStationId(Integer stationId);
    List<Vehicle> findByModelModelId(Integer modelId);
    List<Vehicle> findByBatteryLevelGreaterThanEqual(BigDecimal minBattery);
    List<Vehicle> findByStatus(VehicleStatus status);
    long countByStationStationId(Integer stationId);

    @Query("""
        SELECT v FROM Vehicle v
        WHERE v.station.stationId = :stationId
          AND v.status NOT IN :excludedStatuses
          AND NOT EXISTS (
              SELECT d FROM VehicleDamage d
              WHERE d.vehicle.vehicleId = v.vehicleId
                AND d.status <> com.group7.evr.enums.DamageStatus.RESOLVED
                AND d.affectsSafety = true
          )
          AND NOT EXISTS (
              SELECT c FROM Contract c
              WHERE c.vehicle.vehicleId = v.vehicleId
                AND c.status IN :activeStatuses
                AND c.startTime < :endTime
                AND c.endTime > :startTime
          )
    """)
    List<Vehicle> findAvailableVehiclesForTimeRange(
            @Param("stationId") Integer stationId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("excludedStatuses") Collection<VehicleStatus> excludedStatuses,
            @Param("activeStatuses") Collection<ContractStatus> activeStatuses
    );
}
