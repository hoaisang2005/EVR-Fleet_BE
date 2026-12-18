package com.group7.evr.service.impl;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.Payment;
import com.group7.evr.entity.User;
import com.group7.evr.enums.ChargingPaymentStatus;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.FeedbackCategory;
import com.group7.evr.enums.FeedbackType;
import com.group7.evr.enums.PaymentMethod;
import com.group7.evr.enums.PaymentStatus;
import com.group7.evr.enums.PaymentType;
import com.group7.evr.enums.UserRole;
import com.group7.evr.repository.BookingRepository;
import com.group7.evr.repository.ContractRepository;
import com.group7.evr.repository.FeedbackRepository;
import com.group7.evr.repository.PaymentRepository;
import com.group7.evr.service.RefundRequestService;
import com.group7.evr.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Customer-initiated Refund Request & Admin custom-amount approval workflow.
 * Stores requests in Feedback (FeedbackType.COMPLAINT) with a structured prefix tag
 * and records approved refunds in Payment, requiring zero database schema changes.
 */
@Service
@RequiredArgsConstructor
public class RefundRequestServiceImpl implements RefundRequestService {

    public static final String TAG_PREFIX = "[REFUND_REQUEST|";
    public static final String RENTAL_REFUND_TX_PREFIX = "DEMO-RENTAL-REF-";
    public static final String CHARGING_REFUND_TX_PREFIX = "DEMO-ADM-REF-";
    private static final Pattern TAG_PATTERN = Pattern.compile("^\\[REFUND_REQUEST\\|(CONTRACT|BOOKING):(\\d+)\\]\\s*(.*)$", Pattern.DOTALL);
    private static final Pattern APPROVED_AMOUNT_PATTERN = Pattern.compile("^\\[APPROVED_AMOUNT:([0-9]+(?:\\.[0-9]+)?)\\]\\s*(.*)$", Pattern.DOTALL);

    private final FeedbackRepository feedbackRepository;
    private final ContractRepository contractRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final UserService userService;

    @Override
    @Transactional
    public Map<String, Object> createRefundRequest(Integer userId, String targetType, Integer targetId, String reason) {
        if (userId == null) {
            throw new IllegalArgumentException("Thiếu thông tin người dùng");
        }
        if (targetId == null) {
            throw new IllegalArgumentException("Thiếu mã đơn cần hoàn tiền");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do yêu cầu hoàn tiền");
        }

        String normalizedType = normalizeTargetType(targetType);
        User customer = userService.getUserById(userId);

        Contract contract = null;
        if ("CONTRACT".equals(normalizedType)) {
            contract = contractRepository.findById(targetId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng thuê xe #" + targetId));
            if (contract.getUser() == null || !Objects.equals(contract.getUser().getUserId(), userId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền yêu cầu hoàn tiền cho hợp đồng của người khác");
            }
        } else {
            Booking booking = bookingRepository.findById(targetId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy booking trạm sạc #" + targetId));
            if (booking.getUser() == null || !Objects.equals(booking.getUser().getUserId(), userId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền yêu cầu hoàn tiền cho booking của người khác");
            }
        }

        FinancialSummary financials = computeFinancials(normalizedType, targetId);
        if (financials.maxRefundable.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("Đơn này chưa có khoản thanh toán nào hoặc đã được hoàn toàn bộ số tiền");
        }

        boolean hasPending = feedbackRepository.findByUserUserIdAndType(userId, FeedbackType.COMPLAINT).stream()
                .filter(f -> f.getStatus() == ComplaintStatus.PENDING)
                .map(this::parseTarget)
                .anyMatch(t -> t != null && normalizedType.equals(t.targetType) && Objects.equals(targetId, t.targetId));
        if (hasPending) {
            throw new IllegalStateException("Đơn này đang có yêu cầu hoàn tiền chờ Admin duyệt");
        }

        Feedback request = new Feedback();
        request.setUser(customer);
        request.setContract(contract);
        request.setType(FeedbackType.COMPLAINT);
        request.setCategory(FeedbackCategory.SERVICE);
        request.setStatus(ComplaintStatus.PENDING);
        request.setComment(TAG_PREFIX + normalizedType + ":" + targetId + "] " + reason.trim());
        request.setCreatedAt(LocalDateTime.now());

        Feedback saved = feedbackRepository.save(request);
        userService.logAudit(customer, "Created refund request #" + saved.getFeedbackId() + " for " + normalizedType + " #" + targetId);
        return toResponseMap(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getCustomerRefundRequests(Integer userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Thiếu thông tin người dùng");
        }
        return feedbackRepository.findByUserUserIdAndType(userId, FeedbackType.COMPLAINT).stream()
                .filter(this::isRefundRequest)
                .sorted(Comparator.comparing(Feedback::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toResponseMap)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAdminRefundRequests(String status) {
        List<Feedback> list;
        if (status != null && !status.isBlank()) {
            ComplaintStatus parsedStatus = ComplaintStatus.fromString(status);
            list = feedbackRepository.findByTypeAndStatus(FeedbackType.COMPLAINT, parsedStatus);
        } else {
            list = feedbackRepository.findByType(FeedbackType.COMPLAINT);
        }
        return list.stream()
                .filter(this::isRefundRequest)
                .sorted(Comparator.comparing(Feedback::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toResponseMap)
                .toList();
    }

    @Override
    @Transactional
    public Map<String, Object> approveRefundRequest(Integer adminId, Integer requestId, BigDecimal refundAmount, String adminNote) {
        User admin = requireAdmin(adminId);
        Feedback request = getRefundRequestOrThrow(requestId);
        if (request.getStatus() != ComplaintStatus.PENDING) {
            throw new IllegalStateException("Yêu cầu hoàn tiền này đã được xử lý trước đó (" + request.getStatus().name() + ")");
        }
        if (adminNote == null || adminNote.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do / ghi chú duyệt hoàn tiền");
        }
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Số tiền hoàn phải lớn hơn 0");
        }

        ParsedTarget target = parseTarget(request);
        if (target == null) {
            throw new IllegalStateException("Không xác định được đơn hàng của yêu cầu hoàn tiền #" + requestId);
        }

        FinancialSummary financials = computeFinancials(target.targetType, target.targetId);
        if (refundAmount.compareTo(financials.maxRefundable) > 0) {
            throw new IllegalArgumentException("Số tiền hoàn (" + refundAmount + ") vượt quá số tiền tối đa có thể hoàn (" + financials.maxRefundable + ")");
        }

        LocalDateTime now = LocalDateTime.now();
        PaymentStatus paymentStatus = PaymentStatus.REFUNDED;

        Payment refundPayment = new Payment();
        refundPayment.setMethod(PaymentMethod.E_WALLET);
        refundPayment.setAmount(refundAmount);
        refundPayment.setPaymentDate(now);
        refundPayment.setRefundDate(now);
        refundPayment.setStatus(paymentStatus);
        refundPayment.setIsDemoTransaction(Boolean.TRUE);
        refundPayment.setCreatedByUserId(adminId);
        refundPayment.setUpdatedAt(now);

        if ("BOOKING".equals(target.targetType)) {
            Booking booking = bookingRepository.findById(target.targetId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy booking #" + target.targetId));
            refundPayment.setBooking(booking);
            refundPayment.setPaymentType(PaymentType.CHARGING_BOOKING);
            refundPayment.setTransactionRef(CHARGING_REFUND_TX_PREFIX + target.targetId + "-" + (System.currentTimeMillis() % 100000));
            refundPayment.setNotes("Admin duyệt hoàn tiền yêu cầu #" + requestId + ": " + adminNote.trim());

            BigDecimal newRefundTotal = nvl(booking.getRefundAmount()).add(refundAmount);
            booking.setRefundAmount(newRefundTotal);
            booking.setPaymentStatus(newRefundTotal.compareTo(financials.totalPaid) >= 0
                    ? ChargingPaymentStatus.REFUNDED
                    : ChargingPaymentStatus.PARTIALLY_REFUNDED);
            booking.setUpdatedAt(now);
            bookingRepository.save(booking);
        } else {
            Contract contract = contractRepository.findById(target.targetId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hợp đồng #" + target.targetId));
            refundPayment.setContract(contract);
            refundPayment.setPaymentType(PaymentType.DEPOSIT);
            refundPayment.setTransactionRef(RENTAL_REFUND_TX_PREFIX + target.targetId + "-" + (System.currentTimeMillis() % 100000));
            refundPayment.setNotes("Admin duyệt hoàn tiền hợp đồng #" + target.targetId + " (YC #" + requestId + "): " + adminNote.trim());
        }

        paymentRepository.save(refundPayment);

        request.setStatus(ComplaintStatus.RESOLVED);
        request.setAdminResponse("[APPROVED_AMOUNT:" + refundAmount.stripTrailingZeros().toPlainString() + "] " + adminNote.trim());
        request.setRespondedAt(now);
        request.setRespondedByAdmin(admin);
        Feedback saved = feedbackRepository.save(request);

        userService.logAudit(admin, "Approved refund request #" + requestId + " (" + target.targetType + " #" + target.targetId + ") amount=" + refundAmount);
        return toResponseMap(saved);
    }

    @Override
    @Transactional
    public Map<String, Object> rejectRefundRequest(Integer adminId, Integer requestId, String adminNote) {
        User admin = requireAdmin(adminId);
        Feedback request = getRefundRequestOrThrow(requestId);
        if (request.getStatus() != ComplaintStatus.PENDING) {
            throw new IllegalStateException("Yêu cầu hoàn tiền này đã được xử lý trước đó (" + request.getStatus().name() + ")");
        }
        if (adminNote == null || adminNote.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do từ chối hoàn tiền");
        }

        request.setStatus(ComplaintStatus.REJECTED);
        request.setAdminResponse(adminNote.trim());
        request.setRespondedAt(LocalDateTime.now());
        request.setRespondedByAdmin(admin);
        Feedback saved = feedbackRepository.save(request);

        userService.logAudit(admin, "Rejected refund request #" + requestId + ": " + adminNote.trim());
        return toResponseMap(saved);
    }

    private User requireAdmin(Integer adminId) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yêu cầu quyền Admin để thực hiện");
        }
        User admin = userService.getUserById(adminId);
        if (admin == null || admin.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Admin mới có quyền duyệt hoàn tiền");
        }
        return admin;
    }

    private Feedback getRefundRequestOrThrow(Integer requestId) {
        Feedback feedback = feedbackRepository.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu hoàn tiền #" + requestId));
        if (!isRefundRequest(feedback)) {
            throw new IllegalArgumentException("Bản ghi #" + requestId + " không phải là yêu cầu hoàn tiền");
        }
        return feedback;
    }

    public boolean isRefundRequest(Feedback feedback) {
        return feedback != null
                && feedback.getType() == FeedbackType.COMPLAINT
                && feedback.getComment() != null
                && feedback.getComment().startsWith(TAG_PREFIX);
    }

    private ParsedTarget parseTarget(Feedback feedback) {
        if (feedback == null || feedback.getComment() == null) return null;
        Matcher m = TAG_PATTERN.matcher(feedback.getComment());
        if (!m.matches()) return null;
        return new ParsedTarget(m.group(1), Integer.parseInt(m.group(2)), m.group(3).trim());
    }

    private String normalizeTargetType(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            throw new IllegalArgumentException("Loại đơn hoàn tiền không hợp lệ (CONTRACT hoặc BOOKING)");
        }
        String upper = targetType.trim().toUpperCase();
        if (!"CONTRACT".equals(upper) && !"BOOKING".equals(upper)) {
            throw new IllegalArgumentException("Loại đơn hoàn tiền không hợp lệ: " + targetType);
        }
        return upper;
    }

    private FinancialSummary computeFinancials(String targetType, Integer targetId) {
        if ("BOOKING".equals(targetType)) {
            Booking booking = bookingRepository.findById(targetId).orElse(null);
            List<Payment> payments = paymentRepository.findByBookingBookingId(targetId);

            BigDecimal paidFromPayments = payments.stream()
                    .filter(p -> !isChargingRefundRow(p)
                            && p.getPaymentType() != PaymentType.CHARGING_DEDUCTION)
                    .filter(p -> p.getStatus() != PaymentStatus.FAILED && p.getStatus() != PaymentStatus.PENDING)
                    .map(Payment::getAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal prepaidTotal = booking != null ? nvl(booking.getPrepaidTotal()) : BigDecimal.ZERO;
            BigDecimal totalPaid = paidFromPayments.compareTo(prepaidTotal) >= 0 ? paidFromPayments : prepaidTotal;

            BigDecimal refundedFromPayments = payments.stream()
                    .filter(this::isChargingRefundRow)
                    .filter(p -> p.getStatus() == PaymentStatus.REFUNDED || p.getStatus() == PaymentStatus.PARTIALLY_REFUNDED)
                    .map(Payment::getAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal bookingRefund = booking != null ? nvl(booking.getRefundAmount()) : BigDecimal.ZERO;
            BigDecimal alreadyRefunded = refundedFromPayments.compareTo(bookingRefund) >= 0 ? refundedFromPayments : bookingRefund;

            BigDecimal maxRefundable = totalPaid.subtract(alreadyRefunded).max(BigDecimal.ZERO);
            return new FinancialSummary(totalPaid, alreadyRefunded, maxRefundable);
        } else {
            List<Payment> payments = paymentRepository.findByContractContractId(targetId);

            BigDecimal totalPaid = payments.stream()
                    .filter(p -> !isManualRentalRefundRow(p))
                    .filter(p -> p.getStatus() != PaymentStatus.FAILED && p.getStatus() != PaymentStatus.PENDING)
                    .map(Payment::getAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal alreadyRefunded = payments.stream()
                    .filter(p -> isManualRentalRefundRow(p)
                            || (p.getPaymentType() == PaymentType.DEPOSIT && p.getStatus() == PaymentStatus.REFUNDED))
                    .map(Payment::getAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal maxRefundable = totalPaid.subtract(alreadyRefunded).max(BigDecimal.ZERO);
            return new FinancialSummary(totalPaid, alreadyRefunded, maxRefundable);
        }
    }

    private boolean isManualRentalRefundRow(Payment p) {
        return p != null && p.getTransactionRef() != null && p.getTransactionRef().startsWith(RENTAL_REFUND_TX_PREFIX);
    }

    private boolean isChargingRefundRow(Payment p) {
        if (p == null) return false;
        if (p.getPaymentType() == PaymentType.CHARGING_REFUND) return true;
        String ref = p.getTransactionRef();
        return ref != null && (ref.startsWith(CHARGING_REFUND_TX_PREFIX)
                || ref.startsWith("DEMO-REF-")
                || ref.startsWith("DEMO-CXL-REF-")
                || ref.startsWith("DEMO-PORT-REF-"));
    }

    private Map<String, Object> toResponseMap(Feedback f) {
        ParsedTarget target = parseTarget(f);
        String targetType = target != null ? target.targetType : "CONTRACT";
        Integer targetId = target != null ? target.targetId : (f.getContract() != null ? f.getContract().getContractId() : null);
        String cleanReason = target != null ? target.cleanReason : f.getComment();

        FinancialSummary financials = targetId != null
                ? computeFinancials(targetType, targetId)
                : new FinancialSummary(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        BigDecimal approvedAmount = BigDecimal.ZERO;
        String cleanAdminNote = f.getAdminResponse();
        if (f.getAdminResponse() != null) {
            Matcher m = APPROVED_AMOUNT_PATTERN.matcher(f.getAdminResponse());
            if (m.matches()) {
                approvedAmount = new BigDecimal(m.group(1));
                cleanAdminNote = m.group(2).trim();
            }
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("requestId", f.getFeedbackId());
        map.put("targetType", targetType);
        map.put("targetId", targetId);
        map.put("status", f.getStatus() != null ? f.getStatus().name() : ComplaintStatus.PENDING.name());
        map.put("reason", cleanReason);
        map.put("adminNote", cleanAdminNote);
        map.put("approvedAmount", approvedAmount);
        map.put("totalPaid", financials.totalPaid);
        map.put("alreadyRefunded", financials.alreadyRefunded);
        map.put("maxRefundable", financials.maxRefundable);
        map.put("createdAt", f.getCreatedAt());
        map.put("respondedAt", f.getRespondedAt());
        if (f.getUser() != null) {
            map.put("userId", f.getUser().getUserId());
            map.put("customerName", f.getUser().getName());
            map.put("customerEmail", f.getUser().getEmail());
        }
        if (f.getRespondedByAdmin() != null) {
            map.put("respondedByAdminName", f.getRespondedByAdmin().getName());
        }
        return map;
    }

    private BigDecimal nvl(BigDecimal val) {
        return val != null ? val : BigDecimal.ZERO;
    }

    private record ParsedTarget(String targetType, Integer targetId, String cleanReason) {}

    private record FinancialSummary(BigDecimal totalPaid, BigDecimal alreadyRefunded, BigDecimal maxRefundable) {}
}
