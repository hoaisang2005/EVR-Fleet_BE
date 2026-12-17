package com.group7.evr.repository;

import com.group7.evr.entity.ChargingPolicyConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ChargingPolicyConfigRepository extends JpaRepository<ChargingPolicyConfig, Integer> {
    Optional<ChargingPolicyConfig> findByPolicyKey(String policyKey);
}
