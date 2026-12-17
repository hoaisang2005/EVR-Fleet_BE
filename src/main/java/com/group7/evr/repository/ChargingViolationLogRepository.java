package com.group7.evr.repository;

import com.group7.evr.entity.ChargingViolationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChargingViolationLogRepository extends JpaRepository<ChargingViolationLog, Integer> {
    List<ChargingViolationLog> findByUserUserIdOrderByCreatedAtDesc(Integer userId);
    List<ChargingViolationLog> findAllByOrderByCreatedAtDesc();
    List<ChargingViolationLog> findByBookingBookingIdOrderByCreatedAtDesc(Integer bookingId);
}
