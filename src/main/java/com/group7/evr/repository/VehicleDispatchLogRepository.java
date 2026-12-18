package com.group7.evr.repository;

import com.group7.evr.entity.VehicleDispatchLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VehicleDispatchLogRepository extends JpaRepository<VehicleDispatchLog, Integer> {

    List<VehicleDispatchLog> findAllByOrderByDispatchedAtDesc();

    List<VehicleDispatchLog> findByVehicleVehicleIdOrderByDispatchedAtDesc(Integer vehicleId);
}
