package com.group7.evr.controllers;

import com.group7.evr.service.RefundRequestService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RefundRequestController {

    private final RefundRequestService refundRequestService;

    @PostMapping("/refund-requests")
    public ResponseEntity<Map<String, Object>> createRefundRequest(
            @RequestParam(required = false) Integer userId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId != null ? userId : toIntObj(body.get("userId")), request, true);
        String targetType = body.get("targetType") != null ? body.get("targetType").toString() : null;
        Integer targetId = toIntObj(body.get("targetId"));
        String reason = body.get("reason") != null ? body.get("reason").toString() : null;
        return ResponseEntity.ok(refundRequestService.createRefundRequest(effectiveUserId, targetType, targetId, reason));
    }

    @GetMapping("/refund-requests/my")
    public ResponseEntity<List<Map<String, Object>>> getMyRefundRequests(
            @RequestParam(required = false) Integer userId,
            HttpServletRequest request) {
        Integer effectiveUserId = resolveActorId(userId, request, true);
        return ResponseEntity.ok(refundRequestService.getCustomerRefundRequests(effectiveUserId));
    }

    @GetMapping("/admin/refund-requests")
    public ResponseEntity<List<Map<String, Object>>> getAdminRefundRequests(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(refundRequestService.getAdminRefundRequests(status));
    }

    @PostMapping("/admin/refund-requests/{id}/approve")
    public ResponseEntity<Map<String, Object>> approveRefundRequest(
            @PathVariable Integer id,
            @RequestParam(required = false) Integer adminId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        Integer effectiveAdminId = resolveActorId(adminId != null ? adminId : toIntObj(body.get("adminId")), request, false);
        BigDecimal refundAmount = toDecimal(body.get("refundAmount"));
        String adminNote = body.get("adminNote") != null ? body.get("adminNote").toString() : null;
        return ResponseEntity.ok(refundRequestService.approveRefundRequest(effectiveAdminId, id, refundAmount, adminNote));
    }

    @PostMapping("/admin/refund-requests/{id}/reject")
    public ResponseEntity<Map<String, Object>> rejectRefundRequest(
            @PathVariable Integer id,
            @RequestParam(required = false) Integer adminId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        Integer effectiveAdminId = resolveActorId(adminId != null ? adminId : toIntObj(body.get("adminId")), request, false);
        String adminNote = body.get("adminNote") != null ? body.get("adminNote").toString() : null;
        return ResponseEntity.ok(refundRequestService.rejectRefundRequest(effectiveAdminId, id, adminNote));
    }

    private Integer resolveActorId(Integer requestedId, HttpServletRequest request, boolean strictCustomerCheck) {
        Object idAttr = request.getAttribute("authenticatedUserId");
        Object roleAttr = request.getAttribute("authenticatedUserRole");
        Integer authId = null;
        if (idAttr != null) {
            try {
                authId = Integer.parseInt(idAttr.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        String role = roleAttr != null ? roleAttr.toString() : "";
        if (strictCustomerCheck && authId != null && "CUSTOMER".equalsIgnoreCase(role)) {
            if (requestedId != null && !requestedId.equals(authId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền thao tác thay cho tài khoản khác");
            }
            return authId;
        }
        return authId != null ? authId : requestedId;
    }

    private Integer toIntObj(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        String s = o.toString().trim();
        return s.isEmpty() ? null : Integer.parseInt(s);
    }

    private BigDecimal toDecimal(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal bd) return bd;
        String s = o.toString().trim();
        return s.isEmpty() ? null : new BigDecimal(s);
    }
}
