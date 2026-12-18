package com.group7.evr.repository;

import com.group7.evr.entity.TrafficFine;
import com.group7.evr.enums.TrafficFineStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TrafficFineRepository extends JpaRepository<TrafficFine, Integer> {

    List<TrafficFine> findAllByOrderByCreatedAtDesc();

    List<TrafficFine> findByStatusOrderByCreatedAtDesc(TrafficFineStatus status);

    List<TrafficFine> findByCustomerUserIdOrderByCreatedAtDesc(Integer customerId);

    List<TrafficFine> findByContractContractIdOrderByCreatedAtDesc(Integer contractId);

    long countByCustomerUserIdAndStatus(Integer customerId, TrafficFineStatus status);

    long countByCustomerUserIdAndCustomerReadFalse(Integer customerId);
}
