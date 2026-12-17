package com.group7.evr.service;

import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Model;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;
import com.group7.evr.entity.Vehicle;
import com.group7.evr.enums.ContractStatus;
import com.group7.evr.enums.VehicleStatus;
import com.group7.evr.repository.*;
import com.group7.evr.service.impl.ContractServiceImpl;
import com.group7.evr.service.impl.VehicleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests direct vehicle rental Contract scheduling, 30-min turnover buffer conflict checks,
 * modification, and vehicle availability queries.
 */
@ExtendWith(MockitoExtension.class)
class BookingServiceTimeBookingTest {

    private static final long BUFFER_MINUTES = ContractServiceImpl.TURNOVER_BUFFER_MINUTES;
    private static final DateTimeFormatter SLOT_FORMATTER = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    @Mock private ContractRepository contractRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private VehicleConditionReportRepository reportRepository;
    @Mock private VehicleDamageRepository vehicleDamageRepository;
    @Mock private VehicleCleaningLogRepository cleaningLogRepository;
    @Mock private UserService userService;
    @Mock private EmailService emailService;
    @Mock private UserRepository userRepository;
    @Mock private IssueReportRepository issueReportRepository;
    @Mock private ModelRepository modelRepository;
    @Mock private StationRepository stationRepository;
    @Mock private MaintenanceRepository maintenanceRepository;
    @Mock private StationService stationService;

    private ContractServiceImpl contractService;
    private VehicleServiceImpl vehicleService;

    @BeforeEach
    void setUp() {
        contractService = new ContractServiceImpl(
                contractRepository,
                bookingRepository,
                vehicleRepository,
                paymentRepository,
                reportRepository,
                vehicleDamageRepository,
                userService,
                emailService
        );
        vehicleService = new VehicleServiceImpl(
                vehicleRepository,
                userRepository,
                issueReportRepository,
                modelRepository,
                stationRepository,
                reportRepository,
                maintenanceRepository,
                vehicleDamageRepository,
                cleaningLogRepository,
                userService,
                stationService,
                emailService
        );
    }

    private Vehicle buildVehicle(Integer vehicleId, VehicleStatus status, BigDecimal basePrice) {
        Station station = new Station();
        station.setStationId(1);
        station.setName("Chi Nhánh Hải Châu");

        Model model = new Model();
        model.setModelId(2);
        model.setModelName("VF 6");
        model.setBasePrice(basePrice);

        Vehicle vehicle = new Vehicle();
        vehicle.setVehicleId(vehicleId);
        vehicle.setStation(station);
        vehicle.setModel(model);
        vehicle.setStatus(status);
        return vehicle;
    }

    private User buildUser(Integer userId) {
        User user = new User();
        user.setUserId(userId);
        return user;
    }

    @Test
    void createContract_succeeds_withBufferedCheckAndCalculatesPrice() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(30); // 30h -> 2 days

        Vehicle vehicle = buildVehicle(1, VehicleStatus.AVAILABLE, new BigDecimal("550000"));
        User customer = buildUser(8);

        Contract request = new Contract();
        request.setVehicle(vehicle);
        request.setStation(vehicle.getStation());
        request.setStartTime(start);
        request.setEndTime(end);

        when(vehicleRepository.findById(1)).thenReturn(Optional.of(vehicle));
        when(contractRepository.findConflictingContracts(
                eq(1),
                eq(start.minusMinutes(BUFFER_MINUTES)),
                eq(end.plusMinutes(BUFFER_MINUTES)),
                anyCollection()))
                .thenReturn(Collections.emptyList());
        when(contractRepository.save(any(Contract.class))).thenAnswer(inv -> {
            Contract c = inv.getArgument(0);
            c.setContractId(100);
            return c;
        });

        Contract result = contractService.createContract(request, customer);

        assertNotNull(result);
        assertEquals(new BigDecimal("1100000"), result.getTotalPrice());
        assertEquals(ContractStatus.PENDING, result.getStatus());
        verify(emailService).sendContractConfirmation(result);
    }

    @Test
    void createContract_throws_whenStartTimeIsAfterOrEqualToEndTime() {
        LocalDateTime start = LocalDateTime.now().plusDays(1);
        Contract request = new Contract();
        request.setVehicle(buildVehicle(1, VehicleStatus.AVAILABLE, new BigDecimal("550000")));
        request.setStartTime(start);
        request.setEndTime(start);

        assertThrows(IllegalArgumentException.class, () -> contractService.createContract(request, buildUser(8)));
    }

    @Test
    void createContract_throws_whenStartTimeIsInPast() {
        LocalDateTime start = LocalDateTime.now().minusHours(2);
        LocalDateTime end = LocalDateTime.now().plusHours(4);
        Contract request = new Contract();
        request.setVehicle(buildVehicle(1, VehicleStatus.AVAILABLE, new BigDecimal("550000")));
        request.setStartTime(start);
        request.setEndTime(end);

        assertThrows(IllegalArgumentException.class, () -> contractService.createContract(request, buildUser(8)));
    }

    @Test
    void createContract_throws_whenVehicleIsUnderMaintenance() {
        LocalDateTime start = LocalDateTime.now().plusDays(1);
        LocalDateTime end = start.plusHours(24);
        Vehicle maintenanceVehicle = buildVehicle(2, VehicleStatus.MAINTENANCE, new BigDecimal("550000"));

        Contract request = new Contract();
        request.setVehicle(maintenanceVehicle);
        request.setStation(maintenanceVehicle.getStation());
        request.setStartTime(start);
        request.setEndTime(end);

        when(vehicleRepository.findById(2)).thenReturn(Optional.of(maintenanceVehicle));

        assertThrows(IllegalStateException.class, () -> contractService.createContract(request, buildUser(8)));
    }

    @Test
    void createContract_throwsDetailedMessage_whenTimeConflictOrBufferViolationExists() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(4);
        Vehicle vehicle = buildVehicle(1, VehicleStatus.AVAILABLE, new BigDecimal("550000"));

        Contract existingConflict = new Contract();
        existingConflict.setContractId(50);
        existingConflict.setStartTime(start.minusHours(2));
        existingConflict.setEndTime(start);
        existingConflict.setStatus(ContractStatus.ACTIVE);

        Contract request = new Contract();
        request.setVehicle(vehicle);
        request.setStation(vehicle.getStation());
        request.setStartTime(start);
        request.setEndTime(end);

        when(vehicleRepository.findById(1)).thenReturn(Optional.of(vehicle));
        when(contractRepository.findConflictingContracts(
                eq(1),
                eq(start.minusMinutes(BUFFER_MINUTES)),
                eq(end.plusMinutes(BUFFER_MINUTES)),
                anyCollection()))
                .thenReturn(List.of(existingConflict));

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> contractService.createContract(request, buildUser(8))
        );

        assertTrue(ex.getMessage().contains("30 phút"));
        assertTrue(ex.getMessage().contains(existingConflict.getStartTime().format(SLOT_FORMATTER)));
        assertTrue(ex.getMessage().contains(existingConflict.getEndTime().format(SLOT_FORMATTER)));
    }

    @Test
    void modifyContract_succeeds_excludesSelfWithBufferAndRecalculatesPrice() {
        LocalDateTime start = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0);
        LocalDateTime originalEnd = start.plusHours(24);
        LocalDateTime newEnd = start.plusHours(48);

        Vehicle vehicle = buildVehicle(1, VehicleStatus.AVAILABLE, new BigDecimal("550000"));
        Contract existing = new Contract();
        existing.setContractId(10);
        existing.setVehicle(vehicle);
        existing.setStation(vehicle.getStation());
        existing.setStartTime(start);
        existing.setEndTime(originalEnd);
        existing.setStatus(ContractStatus.PENDING);
        existing.setTotalPrice(new BigDecimal("550000"));

        when(contractRepository.findById(10)).thenReturn(Optional.of(existing));
        when(contractRepository.findConflictingContractsExcludingContract(
                eq(1),
                eq(10),
                eq(start.minusMinutes(BUFFER_MINUTES)),
                eq(newEnd.plusMinutes(BUFFER_MINUTES)),
                anyCollection()))
                .thenReturn(Collections.emptyList());
        when(contractRepository.save(any(Contract.class))).thenAnswer(inv -> inv.getArgument(0));

        Contract updates = new Contract();
        updates.setEndTime(newEnd);

        Contract modified = contractService.modifyContract(10, updates, buildUser(8));

        assertEquals(newEnd, modified.getEndTime());
        assertEquals(new BigDecimal("1100000"), modified.getTotalPrice());
    }

    @Test
    void getAvailableVehicles_validatesTimeRangeAndAppliesBuffer() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withSecond(0).withNano(0);
        assertThrows(IllegalArgumentException.class, () -> vehicleService.getAvailableVehicles(1, start, start));

        LocalDateTime end = start.plusHours(12);
        Vehicle v = buildVehicle(1, VehicleStatus.AVAILABLE, new BigDecimal("450000"));
        when(vehicleRepository.findAvailableVehiclesForTimeRange(
                eq(1),
                eq(start.minusMinutes(BUFFER_MINUTES)),
                eq(end.plusMinutes(BUFFER_MINUTES)),
                anyCollection(),
                anyCollection()))
                .thenReturn(List.of(v));

        List<Vehicle> available = vehicleService.getAvailableVehicles(1, start, end);
        assertEquals(1, available.size());
        assertSame(v, available.get(0));
    }
}
