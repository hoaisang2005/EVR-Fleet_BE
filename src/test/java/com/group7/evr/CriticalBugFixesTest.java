package com.group7.evr;

import com.group7.evr.config.JwtTokenService;
import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.UserService;
import com.group7.evr.service.impl.AdminServiceImpl;
import com.group7.evr.service.impl.ChargingPortServiceImpl;
import com.group7.evr.service.impl.ContractServiceImpl;
import com.group7.evr.service.impl.StationServiceImpl;
import com.group7.evr.service.impl.UserServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CriticalBugFixesTest {

    @Mock private UserRepository userRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private EmailService emailService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtTokenService jwtTokenService;

    @Mock private StationRepository stationRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private ChargingPortRepository chargingPortRepository;
    @Mock private UserService userService;

    @Mock private ContractRepository contractRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private VehicleConditionReportRepository reportRepository;

    @Mock private CustomerRiskFlagRepository customerRiskFlagRepository;
    @Mock private StaffScheduleRepository staffScheduleRepository;
    @Mock private MaintenanceRepository maintenanceRepository;
    @Mock private FeedbackRepository feedbackRepository;

    @InjectMocks private UserServiceImpl userServiceImpl;
    @InjectMocks private StationServiceImpl stationServiceImpl;
    @InjectMocks private ContractServiceImpl contractServiceImpl;
    @InjectMocks private AdminServiceImpl adminServiceImpl;
    @InjectMocks private ChargingPortServiceImpl chargingPortServiceImpl;

    @Test
    void getAllUsers_doesNotThrowWhenPageOutOfRangeOrEmpty() {
        when(userRepository.findAll()).thenReturn(Collections.emptyList());

        Map<String, Object> result = userServiceImpl.getAllUsers(5, 10, "CUSTOMER", "ACTIVE");

        assertNotNull(result);
        assertEquals(0, result.get("totalCount"));
        assertTrue(((List<?>) result.get("users")).isEmpty());
    }

    @Test
    void recalculateStationSlots_prefersChargingPortCountsWhenPortsExist() {
        Station station = new Station();
        station.setStationId(1);
        station.setTotalSlots(10);
        station.setAvailableSlots(10);

        when(stationRepository.findById(1)).thenReturn(Optional.of(station));
        when(chargingPortRepository.countByStationStationId(1)).thenReturn(4L);
        when(chargingPortRepository.countByStationStationIdAndStatus(1, ChargingPortStatus.AVAILABLE)).thenReturn(3L);
        when(stationRepository.save(any(Station.class))).thenAnswer(inv -> inv.getArgument(0));

        stationServiceImpl.recalculateStationSlots(1);

        assertEquals(4, station.getTotalSlots());
        assertEquals(3, station.getAvailableSlots());
        verify(vehicleRepository, never()).findByStationStationId(any());
    }

    @Test
    void settleContract_doesNotDuplicatePaymentWhenAlreadyFullyPaid() {
        Contract contract = new Contract();
        contract.setContractId(10);
        contract.setTotalPrice(new BigDecimal("1000000"));
        contract.setEndTime(LocalDateTime.now().plusHours(1));
        contract.setActualReturnTime(LocalDateTime.now());

        Payment existing = new Payment();
        existing.setPaymentId(99);
        existing.setContract(contract);
        existing.setPaymentType(PaymentType.RENTAL_CONTRACT);
        existing.setAmount(new BigDecimal("1000000"));
        existing.setStatus(PaymentStatus.SUCCESS);

        User actor = new User();
        actor.setUserId(8);

        when(contractRepository.findById(10)).thenReturn(Optional.of(contract));
        when(paymentRepository.findByContractContractId(10)).thenReturn(List.of(existing));

        Map<String, Object> settlement = contractServiceImpl.settleContract(10, actor, "E_WALLET");

        assertEquals(Boolean.TRUE, settlement.get("alreadySettled"));
        assertEquals(BigDecimal.ZERO, settlement.get("remainingDue"));
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void adminFlagCustomer_and_createStaffSchedule_workEndToEnd() {
        User customer = new User();
        customer.setUserId(8);
        customer.setRole(UserRole.CUSTOMER);

        User admin = new User();
        admin.setUserId(1);
        admin.setRole(UserRole.ADMIN);

        when(userRepository.findById(8)).thenReturn(Optional.of(customer));
        when(userRepository.findById(1)).thenReturn(Optional.of(admin));
        when(customerRiskFlagRepository.save(any(CustomerRiskFlag.class))).thenAnswer(inv -> {
            CustomerRiskFlag f = inv.getArgument(0);
            f.setFlagId(1);
            return f;
        });

        CustomerRiskFlag flag = adminServiceImpl.flagCustomer(8, 1, "Late return", 7);
        assertEquals(7, flag.getRiskScore());
        assertEquals("Late return", flag.getReason());

        User staff = new User();
        staff.setUserId(2);
        staff.setRole(UserRole.STAFF);
        Station station = new Station();
        station.setStationId(1);

        when(userRepository.findById(2)).thenReturn(Optional.of(staff));
        when(stationRepository.findById(1)).thenReturn(Optional.of(station));
        when(staffScheduleRepository.findByStaffUserIdOrderByShiftStartDesc(2)).thenReturn(Collections.emptyList());
        when(staffScheduleRepository.save(any(StaffSchedule.class))).thenAnswer(inv -> {
            StaffSchedule s = inv.getArgument(0);
            s.setScheduleId(5);
            return s;
        });

        StaffSchedule schedule = adminServiceImpl.createStaffSchedule(
                2, 1,
                LocalDateTime.of(2026, 12, 10, 7, 0),
                LocalDateTime.of(2026, 12, 10, 15, 0),
                "Morning"
        );
        assertEquals(5, schedule.getScheduleId());
        assertEquals("Morning", schedule.getShiftType());
    }

    @Test
    void jwtTokenService_generatesAndValidatesSignedTokenAndRejectsTampering() {
        JwtTokenService service = new JwtTokenService("test-secret-key-for-evr-unit-tests-32bytes", 3600000L);
        User user = new User();
        user.setUserId(42);
        user.setEmail("staff@evr.com");
        user.setRole(UserRole.STAFF);

        String token = service.generateToken(user);
        Map<String, Object> claims = service.parseAndValidate(token);
        assertEquals("42", claims.get("sub"));
        assertEquals("STAFF", claims.get("role"));

        // Tampered token must be rejected
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThrows(IllegalArgumentException.class, () -> service.parseAndValidate(tampered));
    }

    @Test
    void deletePort_blocksWhenActiveChargingBookingsExist() {
        ChargingPort port = new ChargingPort();
        port.setPortId(7);
        port.setPortCode("HC-DC01");

        Booking activeBooking = new Booking();
        activeBooking.setBookingId(101);
        activeBooking.setBookingStatus(BookingStatus.CONFIRMED);

        when(chargingPortRepository.findById(7)).thenReturn(Optional.of(port));
        when(bookingRepository.findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(eq(7), any()))
                .thenReturn(List.of(activeBooking));

        assertThrows(IllegalStateException.class, () -> chargingPortServiceImpl.deletePort(7));
        verify(chargingPortRepository, never()).delete(any());
    }

    @Test
    void demandForecast_computesRealSegmentMetricsFromContractsAndBookings() {
        Contract c1 = new Contract();
        c1.setStatus(ContractStatus.COMPLETED);
        Booking b1 = new Booking();
        b1.setBookingStatus(BookingStatus.COMPLETED);
        Vehicle v1 = new Vehicle();
        v1.setStatus(VehicleStatus.RENTED);

        when(contractRepository.findAll()).thenReturn(List.of(c1));
        when(bookingRepository.findAll()).thenReturn(List.of(b1));
        when(vehicleRepository.findAll()).thenReturn(List.of(v1));

        Map<String, Object> forecast = adminServiceImpl.getDemandForecast(null);
        assertNotNull(forecast.get("predictedDemand"));
        assertTrue(((Number) forecast.get("predictedDemand")).longValue() >= 2L);
        assertEquals(2, ((List<?>) forecast.get("demandBySegment")).size());
    }

    @Test
    void settleContract_appliesCappedLateFeeTiers() {
        LocalDateTime end = LocalDateTime.of(2026, 12, 12, 18, 0);
        User actor = new User();
        actor.setUserId(8);
        when(paymentRepository.findByContractContractId(anyInt())).thenReturn(Collections.emptyList());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        // 45 min late (30-60 min grace) -> 0 VND
        Contract cGrace = new Contract();
        cGrace.setContractId(101);
        cGrace.setTotalPrice(new BigDecimal("450000"));
        cGrace.setEndTime(end);
        cGrace.setActualReturnTime(end.plusMinutes(45));
        when(contractRepository.findById(101)).thenReturn(Optional.of(cGrace));
        assertEquals(BigDecimal.ZERO, contractServiceImpl.settleContract(101, actor, "CASH").get("lateFee"));

        // 90 min late (between 1h and 2h) -> 50,000 VND
        Contract cMid = new Contract();
        cMid.setContractId(102);
        cMid.setTotalPrice(new BigDecimal("450000"));
        cMid.setEndTime(end);
        cMid.setActualReturnTime(end.plusMinutes(90));
        when(contractRepository.findById(102)).thenReturn(Optional.of(cMid));
        assertEquals(new BigDecimal("50000"), contractServiceImpl.settleContract(102, actor, "CASH").get("lateFee"));

        // 12 hours late (2h..24h cap) -> 100,000 VND
        Contract cWithin24h = new Contract();
        cWithin24h.setContractId(103);
        cWithin24h.setTotalPrice(new BigDecimal("450000"));
        cWithin24h.setEndTime(end);
        cWithin24h.setActualReturnTime(end.plusHours(12));
        when(contractRepository.findById(103)).thenReturn(Optional.of(cWithin24h));
        assertEquals(new BigDecimal("100000"), contractServiceImpl.settleContract(103, actor, "CASH").get("lateFee"));

        // 30 hours late (> 24h cap) -> 200,000 VND
        Contract cOver24h = new Contract();
        cOver24h.setContractId(104);
        cOver24h.setTotalPrice(new BigDecimal("450000"));
        cOver24h.setEndTime(end);
        cOver24h.setActualReturnTime(end.plusHours(30));
        when(contractRepository.findById(104)).thenReturn(Optional.of(cOver24h));
        assertEquals(new BigDecimal("200000"), contractServiceImpl.settleContract(104, actor, "CASH").get("lateFee"));
    }
}
