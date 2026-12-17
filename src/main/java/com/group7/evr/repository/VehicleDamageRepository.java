package com.group7.evr.repository;

import com.group7.evr.entity.VehicleDamage;
import com.group7.evr.enums.DamageStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VehicleDamageRepository extends JpaRepository<VehicleDamage, Integer> {
    List<VehicleDamage> findByVehicleVehicleIdOrderByDetectedAtDesc(Integer vehicleId);
    List<VehicleDamage> findByVehicleVehicleIdAndStatusNotOrderByDetectedAtDesc(Integer vehicleId, DamageStatus status);
    List<VehicleDamage> findByCustomerUserIdOrderByDetectedAtDesc(Integer customerId);
    List<VehicleDamage> findByContractContractIdOrderByDetectedAtDesc(Integer contractId);
    List<VehicleDamage> findAllByOrderByDetectedAtDesc();
}
