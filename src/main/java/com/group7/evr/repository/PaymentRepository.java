package com.group7.evr.repository;

import com.group7.evr.entity.Payment;
import com.group7.evr.enums.PaymentType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Integer> {
    List<Payment> findByContractContractId(Integer contractId);
    List<Payment> findByBookingBookingId(Integer bookingId);
    List<Payment> findByPaymentType(PaymentType paymentType);
}
