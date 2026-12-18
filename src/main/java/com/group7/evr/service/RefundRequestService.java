package com.group7.evr.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface RefundRequestService {
    Map<String, Object> createRefundRequest(Integer userId, String targetType, Integer targetId, String reason);

    List<Map<String, Object>> getCustomerRefundRequests(Integer userId);

    List<Map<String, Object>> getAdminRefundRequests(String status);

    Map<String, Object> approveRefundRequest(Integer adminId, Integer requestId, BigDecimal refundAmount, String adminNote);

    Map<String, Object> rejectRefundRequest(Integer adminId, Integer requestId, String adminNote);
}
