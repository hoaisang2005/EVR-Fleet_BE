package com.group7.evr.repository;

import com.group7.evr.entity.ChargingAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChargingAuditLogRepository extends JpaRepository<ChargingAuditLog, Integer> {
    List<ChargingAuditLog> findByEntityTypeAndEntityIdOrderByCreatedAtDesc(String entityType, Integer entityId);
    List<ChargingAuditLog> findTop100ByOrderByCreatedAtDesc();
}
