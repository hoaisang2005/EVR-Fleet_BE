package com.group7.evr.repository;

import com.group7.evr.entity.VehicleCleaningLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VehicleCleaningLogRepository extends JpaRepository<VehicleCleaningLog, Integer> {
    List<VehicleCleaningLog> findByVehicleVehicleIdOrderByCleanedAtDesc(Integer vehicleId);
    List<VehicleCleaningLog> findByContractContractIdOrderByCleanedAtDesc(Integer contractId);
}
