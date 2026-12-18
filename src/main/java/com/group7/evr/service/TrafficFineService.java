package com.group7.evr.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface TrafficFineService {

    Map<String, Object> lookupContractByPlateAndTime(String plateNumber, LocalDateTime violationTime);

    Map<String, Object> createTrafficFine(Integer staffId, Map<String, Object> payload);

    List<Map<String, Object>> getAllFines(String status);

    List<Map<String, Object>> getCustomerFines(Integer customerId);

    Map<String, Object> getCustomerFineSummary(Integer customerId);

    Map<String, Object> markFineAsRead(Integer fineId, Integer customerId);

    Map<String, Object> payFineByCustomer(Integer fineId, Integer customerId, String paymentMethod);

    Map<String, Object> updateFineStatus(Integer fineId, Integer staffId, String status,
                                         String paymentMethod, String notes);
}
