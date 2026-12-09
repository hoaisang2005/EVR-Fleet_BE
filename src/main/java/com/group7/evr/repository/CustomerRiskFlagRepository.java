package com.group7.evr.repository;

import com.group7.evr.entity.CustomerRiskFlag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerRiskFlagRepository extends JpaRepository<CustomerRiskFlag, Integer> {
    List<CustomerRiskFlag> findByCustomerUserIdOrderByCreatedAtAsc(Integer customerId);
}
