package com.group7.evr.service;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.Payment;
import com.group7.evr.entity.User;
import com.group7.evr.enums.ChargingPaymentStatus;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.FeedbackType;
import com.group7.evr.enums.PaymentStatus;
import com.group7.evr.enums.PaymentType;
import com.group7.evr.enums.UserRole;
import com.group7.evr.repository.BookingRepository;
import com.group7.evr.repository.ContractRepository;
import com.group7.evr.repository.FeedbackRepository;
import com.group7.evr.repository.PaymentRepository;
import com.group7.evr.service.impl.RefundRequestServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefundRequestServiceImplTest {

    @Mock private FeedbackRepository feedbackRepository;
    @Mock private ContractRepository contractRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private UserService userService;

    private RefundRequestServiceImpl refundRequestService;

    private User customer;
    private User otherCustomer;
    private User admin;
    private Booking booking;
    private Contract contract;

    @BeforeEach
    void setUp() {
        refundRequestService = new RefundRequestServiceImpl(
                feedbackRepository,
                contractRepository,
                bookingRepository,
                paymentRepository,
                userService
        );

        customer = new User();
        customer.setUserId(10);
        customer.setName("Nguyen Van A");
        customer.setEmail("a@test.com");
        customer.setRole(UserRole.CUSTOMER);

        otherCustomer = new User();
        otherCustomer.setUserId(99);
        otherCustomer.setName("Other User");
        otherCustomer.setRole(UserRole.CUSTOMER);

        admin = new User();
        admin.setUserId(1);
        admin.setName("Admin EVR");
        admin.setRole(UserRole.ADMIN);

        booking = new Booking();
        booking.setBookingId(201);
        booking.setUser(customer);
        booking.setPrepaidTotal(new BigDecimal("150000"));
        booking.setRefundAmount(BigDecimal.ZERO);

        contract = new Contract();
        contract.setContractId(301);
        contract.setUser(customer);
        contract.setTotalPrice(new BigDecimal("1000000"));
    }

    @Test
    void createRefundRequest_forBooking_succeedsAndComputesFinancials() {
        Payment paid = new Payment();
        paid.setPaymentType(PaymentType.CHARGING_DEPOSIT);
        paid.setStatus(PaymentStatus.HELD);
        paid.setAmount(new BigDecimal("150000"));

        when(userService.getUserById(10)).thenReturn(customer);
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of(paid));
        when(feedbackRepository.findByUserUserIdAndType(10, FeedbackType.COMPLAINT)).thenReturn(List.of());
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> {
            Feedback f = inv.getArgument(0);
            f.setFeedbackId(500);
            return f;
        });

        Map<String, Object> result = refundRequestService.createRefundRequest(10, "BOOKING", 201, "Trụ sạc lỗi kết nối");

        assertEquals(500, result.get("requestId"));
        assertEquals("BOOKING", result.get("targetType"));
        assertEquals(201, result.get("targetId"));
        assertEquals("PENDING", result.get("status"));
        assertEquals("Trụ sạc lỗi kết nối", result.get("reason"));
        assertEquals(0, new BigDecimal("150000").compareTo((BigDecimal) result.get("maxRefundable")));
        verify(userService).logAudit(eq(customer), contains("Created refund request #500"));
    }

    @Test
    void createRefundRequest_forContract_succeedsAndLinksContract() {
        Payment deposit = new Payment();
        deposit.setPaymentType(PaymentType.DEPOSIT);
        deposit.setStatus(PaymentStatus.HELD);
        deposit.setAmount(new BigDecimal("300000"));

        when(userService.getUserById(10)).thenReturn(customer);
        when(contractRepository.findById(301)).thenReturn(Optional.of(contract));
        when(paymentRepository.findByContractContractId(301)).thenReturn(List.of(deposit));
        when(feedbackRepository.findByUserUserIdAndType(10, FeedbackType.COMPLAINT)).thenReturn(List.of());
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> {
            Feedback f = inv.getArgument(0);
            f.setFeedbackId(501);
            return f;
        });

        Map<String, Object> result = refundRequestService.createRefundRequest(10, "CONTRACT", 301, "Trả xe sớm hơn dự kiến");

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbackRepository).save(captor.capture());
        assertEquals(contract, captor.getValue().getContract());
        assertTrue(captor.getValue().getComment().startsWith("[REFUND_REQUEST|CONTRACT:301]"));
        assertEquals(0, new BigDecimal("300000").compareTo((BigDecimal) result.get("maxRefundable")));
    }

    @Test
    void createRefundRequest_throwsForbidden_whenAnotherCustomerRequests() {
        when(userService.getUserById(99)).thenReturn(otherCustomer);
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> refundRequestService.createRefundRequest(99, "BOOKING", 201, "Xin hoàn tiền"));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void createRefundRequest_throwsIllegalState_whenNothingRefundable() {
        booking.setPrepaidTotal(BigDecimal.ZERO);
        when(userService.getUserById(10)).thenReturn(customer);
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of());

        assertThrows(IllegalStateException.class,
                () -> refundRequestService.createRefundRequest(10, "BOOKING", 201, "Chưa thanh toán"));
    }

    @Test
    void createRefundRequest_throwsIllegalState_whenDuplicatePendingExists() {
        Feedback existing = new Feedback();
        existing.setFeedbackId(1);
        existing.setType(FeedbackType.COMPLAINT);
        existing.setStatus(ComplaintStatus.PENDING);
        existing.setComment("[REFUND_REQUEST|BOOKING:201] Đang chờ duyệt");

        when(userService.getUserById(10)).thenReturn(customer);
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of());
        when(feedbackRepository.findByUserUserIdAndType(10, FeedbackType.COMPLAINT)).thenReturn(List.of(existing));

        assertThrows(IllegalStateException.class,
                () -> refundRequestService.createRefundRequest(10, "BOOKING", 201, "Gửi lại"));
    }

    @Test
    void approveRefundRequest_partialForBooking_createsChargingRefundAndUpdatesBooking() {
        Feedback pendingReq = new Feedback();
        pendingReq.setFeedbackId(600);
        pendingReq.setUser(customer);
        pendingReq.setType(FeedbackType.COMPLAINT);
        pendingReq.setStatus(ComplaintStatus.PENDING);
        pendingReq.setComment("[REFUND_REQUEST|BOOKING:201] Trụ sạc ngắt giữa chừng");

        Payment paid = new Payment();
        paid.setPaymentType(PaymentType.CHARGING_DEPOSIT);
        paid.setStatus(PaymentStatus.HELD);
        paid.setAmount(new BigDecimal("150000"));

        when(userService.getUserById(1)).thenReturn(admin);
        when(feedbackRepository.findById(600)).thenReturn(Optional.of(pendingReq));
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of(paid));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = refundRequestService.approveRefundRequest(
                1, 600, new BigDecimal("80000"), "Hỗ trợ hoàn 80k do lỗi trụ");

        assertEquals("RESOLVED", result.get("status"));
        assertEquals(0, new BigDecimal("80000").compareTo((BigDecimal) result.get("approvedAmount")));
        assertEquals("Hỗ trợ hoàn 80k do lỗi trụ", result.get("adminNote"));

        ArgumentCaptor<Payment> payCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(payCaptor.capture());
        Payment savedPay = payCaptor.getValue();
        assertEquals(PaymentType.CHARGING_BOOKING, savedPay.getPaymentType());
        assertEquals(PaymentStatus.REFUNDED, savedPay.getStatus());
        assertTrue(savedPay.getTransactionRef().startsWith(RefundRequestServiceImpl.CHARGING_REFUND_TX_PREFIX));
        assertEquals(0, new BigDecimal("80000").compareTo(savedPay.getAmount()));

        assertEquals(0, new BigDecimal("80000").compareTo(booking.getRefundAmount()));
        assertEquals(ChargingPaymentStatus.PARTIALLY_REFUNDED, booking.getPaymentStatus());
    }

    @Test
    void approveRefundRequest_fullForContract_createsRentalRefundPaymentAndResolves() {
        Feedback pendingReq = new Feedback();
        pendingReq.setFeedbackId(601);
        pendingReq.setUser(customer);
        pendingReq.setContract(contract);
        pendingReq.setType(FeedbackType.COMPLAINT);
        pendingReq.setStatus(ComplaintStatus.PENDING);
        pendingReq.setComment("[REFUND_REQUEST|CONTRACT:301] Hoàn cọc hợp đồng");

        Payment deposit = new Payment();
        deposit.setPaymentType(PaymentType.DEPOSIT);
        deposit.setStatus(PaymentStatus.HELD);
        deposit.setAmount(new BigDecimal("300000"));

        when(userService.getUserById(1)).thenReturn(admin);
        when(feedbackRepository.findById(601)).thenReturn(Optional.of(pendingReq));
        when(contractRepository.findById(301)).thenReturn(Optional.of(contract));
        when(paymentRepository.findByContractContractId(301)).thenReturn(List.of(deposit));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = refundRequestService.approveRefundRequest(
                1, 601, new BigDecimal("300000"), "Duyệt hoàn đủ 100% cọc");

        assertEquals("RESOLVED", result.get("status"));
        assertEquals(0, new BigDecimal("300000").compareTo((BigDecimal) result.get("approvedAmount")));

        ArgumentCaptor<Payment> payCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(payCaptor.capture());
        Payment savedPay = payCaptor.getValue();
        assertEquals(PaymentType.DEPOSIT, savedPay.getPaymentType());
        assertEquals(PaymentStatus.REFUNDED, savedPay.getStatus());
        assertTrue(savedPay.getTransactionRef().startsWith(RefundRequestServiceImpl.RENTAL_REFUND_TX_PREFIX));
    }

    @Test
    void approveRefundRequest_throwsIllegalArgument_whenExceedingMaxRefundable() {
        Feedback pendingReq = new Feedback();
        pendingReq.setFeedbackId(602);
        pendingReq.setUser(customer);
        pendingReq.setType(FeedbackType.COMPLAINT);
        pendingReq.setStatus(ComplaintStatus.PENDING);
        pendingReq.setComment("[REFUND_REQUEST|BOOKING:201] Xin hoàn");

        when(userService.getUserById(1)).thenReturn(admin);
        when(feedbackRepository.findById(602)).thenReturn(Optional.of(pendingReq));
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of());

        assertThrows(IllegalArgumentException.class,
                () -> refundRequestService.approveRefundRequest(1, 602, new BigDecimal("200000"), "Quá hạn mức"));
    }

    @Test
    void approveRefundRequest_throwsIllegalArgument_whenAmountZeroOrNegative() {
        Feedback pendingReq = new Feedback();
        pendingReq.setFeedbackId(603);
        pendingReq.setType(FeedbackType.COMPLAINT);
        pendingReq.setStatus(ComplaintStatus.PENDING);
        pendingReq.setComment("[REFUND_REQUEST|BOOKING:201] Xin hoàn");

        when(userService.getUserById(1)).thenReturn(admin);
        when(feedbackRepository.findById(603)).thenReturn(Optional.of(pendingReq));

        assertThrows(IllegalArgumentException.class,
                () -> refundRequestService.approveRefundRequest(1, 603, BigDecimal.ZERO, "Lý do"));
        assertThrows(IllegalArgumentException.class,
                () -> refundRequestService.approveRefundRequest(1, 603, new BigDecimal("-5000"), "Lý do"));
    }

    @Test
    void approveRefundRequest_throwsIllegalState_whenAlreadyProcessed() {
        Feedback resolvedReq = new Feedback();
        resolvedReq.setFeedbackId(604);
        resolvedReq.setType(FeedbackType.COMPLAINT);
        resolvedReq.setStatus(ComplaintStatus.RESOLVED);
        resolvedReq.setComment("[REFUND_REQUEST|BOOKING:201] Đã xử lý");

        when(userService.getUserById(1)).thenReturn(admin);
        when(feedbackRepository.findById(604)).thenReturn(Optional.of(resolvedReq));

        assertThrows(IllegalStateException.class,
                () -> refundRequestService.approveRefundRequest(1, 604, new BigDecimal("50000"), "Duyệt lại"));
    }

    @Test
    void approveRefundRequest_throwsForbidden_whenActorIsNotAdmin() {
        when(userService.getUserById(10)).thenReturn(customer);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> refundRequestService.approveRefundRequest(10, 600, new BigDecimal("50000"), "Tự duyệt"));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void rejectRefundRequest_updatesStatusToRejectedWithNote() {
        Feedback pendingReq = new Feedback();
        pendingReq.setFeedbackId(605);
        pendingReq.setUser(customer);
        pendingReq.setType(FeedbackType.COMPLAINT);
        pendingReq.setStatus(ComplaintStatus.PENDING);
        pendingReq.setComment("[REFUND_REQUEST|BOOKING:201] Yêu cầu hoàn");

        when(userService.getUserById(1)).thenReturn(admin);
        when(feedbackRepository.findById(605)).thenReturn(Optional.of(pendingReq));
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of());
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = refundRequestService.rejectRefundRequest(1, 605, "Không đủ điều kiện hoàn");

        assertEquals("REJECTED", result.get("status"));
        assertEquals("Không đủ điều kiện hoàn", result.get("adminNote"));
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) result.get("approvedAmount")));
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void getAdminRefundRequests_filtersOnlyTaggedRefundRequests() {
        Feedback normalComplaint = new Feedback();
        normalComplaint.setFeedbackId(1);
        normalComplaint.setType(FeedbackType.COMPLAINT);
        normalComplaint.setStatus(ComplaintStatus.PENDING);
        normalComplaint.setComment("Xe hơi bẩn");
        normalComplaint.setCreatedAt(LocalDateTime.now().minusHours(2));

        Feedback refundReq = new Feedback();
        refundReq.setFeedbackId(2);
        refundReq.setUser(customer);
        refundReq.setType(FeedbackType.COMPLAINT);
        refundReq.setStatus(ComplaintStatus.PENDING);
        refundReq.setComment("[REFUND_REQUEST|BOOKING:201] Xin hoàn tiền");
        refundReq.setCreatedAt(LocalDateTime.now());

        when(feedbackRepository.findByTypeAndStatus(FeedbackType.COMPLAINT, ComplaintStatus.PENDING))
                .thenReturn(List.of(normalComplaint, refundReq));
        when(bookingRepository.findById(201)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingBookingId(201)).thenReturn(List.of());

        List<Map<String, Object>> results = refundRequestService.getAdminRefundRequests("PENDING");

        assertEquals(1, results.size());
        assertEquals(2, results.get(0).get("requestId"));
        assertEquals("Xin hoàn tiền", results.get(0).get("reason"));
    }
}
