package com.group7.evr;

import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.ChargingPortService;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.UserService;
import com.group7.evr.service.impl.BookingServiceImpl;
import com.group7.evr.service.impl.ContractServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DomainLogicTests {

    @Mock private ContractRepository contractRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private ChargingPortRepository chargingPortRepository;
    @Mock private StationRepository stationRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private VehicleConditionReportRepository reportRepository;
    @Mock private ChargingPortService chargingPortService;
    @Mock private UserService userService;
    @Mock private EmailService emailService;

    @InjectMocks private ContractServiceImpl contractService;
    @InjectMocks private BookingServiceImpl bookingService;

    @Test
    void createDirectVehicleContract_calculatesPriceAndSavesContract() {
        User customer = new User();
        customer.setUserId(8);
        customer.setName("Nguyen Thi Thuy");

        Station station = new Station();
        station.setStationId(1);
        station.setName("Chi Nhanh Hai Chau");

        Model model = new Model();
        model.setModelName("VF 8");
        model.setBasePrice(new BigDecimal("950000"));

        Vehicle vehicle = new Vehicle();
        vehicle.setVehicleId(10);
        vehicle.setStation(station);
        vehicle.setModel(model);
        vehicle.setStatus(VehicleStatus.AVAILABLE);

        Contract req = new Contract();
        req.setVehicle(vehicle);
        req.setStation(station);
        req.setStartTime(LocalDateTime.now().plusHours(2));
        req.setEndTime(LocalDateTime.now().plusHours(26)); // 1 day

        when(vehicleRepository.findById(10)).thenReturn(Optional.of(vehicle));
        when(contractRepository.findConflictingContracts(eq(10), any(), any(), anyCollection()))
                .thenReturn(Collections.emptyList());
        when(contractRepository.save(any(Contract.class))).thenAnswer(inv -> {
            Contract c = inv.getArgument(0);
            c.setContractId(101);
            return c;
        });

        Contract saved = contractService.createContract(req, customer);

        assertEquals(101, saved.getContractId());
        assertEquals(ContractStatus.PENDING, saved.getStatus());
        assertEquals(new BigDecimal("950000"), saved.getTotalPrice());
        verify(emailService).sendContractConfirmation(saved);
    }

    @Test
    void completeChargingBooking_calculatesHybridPriceAndCreatesUnifiedPayment() {
        User staff = new User();
        staff.setUserId(2);
        staff.setRole(UserRole.STAFF);

        Station station = new Station();
        station.setStationId(1);
        station.setOperatingHours("07:00-22:00");

        ChargingPort port = new ChargingPort();
        port.setPortId(2);
        port.setPortCode("HC-DC01");
        port.setStation(station);
        port.setHourlyRate(new BigDecimal("30000"));
        port.setPricePerKwh(new BigDecimal("4000"));
        port.setIdleFeePerMinute(new BigDecimal("2000"));
        port.setStatus(ChargingPortStatus.OCCUPIED);

        Booking booking = new Booking();
        booking.setBookingId(55);
        booking.setPort(port);
        booking.setStation(station);
        booking.setStartTime(LocalDateTime.now().minusMinutes(60));
        booking.setEndTime(LocalDateTime.now().plusMinutes(10));
        booking.setActualStartTime(LocalDateTime.now().minusMinutes(60));
        booking.setStartBattery(new BigDecimal("20"));
        booking.setBookingStatus(BookingStatus.CHARGING);

        when(bookingRepository.findById(55)).thenReturn(Optional.of(booking));
        when(userService.getUserById(2)).thenReturn(staff);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = bookingService.completeChargingSession(
                55, 2, new BigDecimal("85"), new BigDecimal("30"), "VNPAY"
        );

        Booking completed = (Booking) result.get("booking");
        assertEquals(BookingStatus.COMPLETED, completed.getBookingStatus());
        assertEquals(ChargingPortStatus.AVAILABLE, port.getStatus());
        // 60 min * 30,000/h = 30,000 + 30 kWh * 4,000 = 120,000 => 150,000
        assertEquals(new BigDecimal("150000"), completed.getTotalPrice());

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        Payment payment = paymentCaptor.getValue();
        assertEquals(PaymentType.CHARGING_BOOKING, payment.getPaymentType());
        assertNull(payment.getContract());
        assertEquals(completed, payment.getBooking());
        assertEquals(new BigDecimal("150000"), payment.getAmount());
    }

    @Test
    void createChargingBooking_rejectsOverlappingReservation() {
        User customer = new User();
        customer.setUserId(8);
        Station station = new Station();
        station.setStationId(1);
        station.setOperatingHours("24/7");

        ChargingPort port = new ChargingPort();
        port.setPortId(2);
        port.setPortCode("HC-DC01");
        port.setStation(station);
        port.setStatus(ChargingPortStatus.AVAILABLE);

        LocalDateTime start = LocalDateTime.now().plusHours(2);
        LocalDateTime end = start.plusHours(1);

        Booking existing = new Booking();
        existing.setBookingId(9);
        existing.setStartTime(start);
        existing.setEndTime(end);

        when(userService.getUserById(8)).thenReturn(customer);
        when(chargingPortRepository.findByIdForUpdate(2)).thenReturn(Optional.of(port));
        when(bookingRepository.findOverlappingPortBookings(eq(2), eq(start), eq(end), anyCollection()))
                .thenReturn(List.of(existing));

        assertThrows(IllegalStateException.class, () ->
                bookingService.createChargingBooking(8, 1, 2, null, "43A-12345", start, end, null));
    }
}
