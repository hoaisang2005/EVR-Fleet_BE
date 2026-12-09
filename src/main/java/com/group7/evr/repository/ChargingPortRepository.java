package com.group7.evr.repository;

import com.group7.evr.entity.ChargingPort;
import com.group7.evr.enums.ChargingPortStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ChargingPortRepository extends JpaRepository<ChargingPort, Integer> {
    List<ChargingPort> findByStationStationId(Integer stationId);
    List<ChargingPort> findByStationStationIdAndStatus(Integer stationId, ChargingPortStatus status);
    long countByStationStationId(Integer stationId);
    long countByStationStationIdAndStatus(Integer stationId, ChargingPortStatus status);
    boolean existsByStationStationIdAndPortCodeIgnoreCase(Integer stationId, String portCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ChargingPort p WHERE p.portId = :portId")
    Optional<ChargingPort> findByIdForUpdate(@Param("portId") Integer portId);
}
