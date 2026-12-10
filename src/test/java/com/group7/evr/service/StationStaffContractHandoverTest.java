package com.group7.evr.service;

import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.impl.StationStaffServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StationStaffContractHandoverTest {

    @Mock private VehicleRepository vehicleRepository;
    @Mock private UserRepository userRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private ContractRepository contractRepository;
    @Mock private VehicleConditionReportRepository reportRepository;
    @Mock private FeedbackRepository feedbackRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private MaintenanceRepository maintenanceRepository;

    @InjectMocks
    private StationStaffServiceImpl staffService;

    private Station station1;
    private Station station2;
    private User staff;
    private Vehicle vehicle;
    private Contract contract;

    @BeforeEach
    void setUp() {
        station1 = new Station();
        station1.setStationId(1);
        station1.setName("Chi Nhánh Hải Châu");

        station2 = new Station();
        station2.setStationId(2);
        station2.setName("Chi Nhánh Thanh Khê");

        staff = new User();
        staff.setUserId(2);
        staff.setName("Trần Văn Hùng");
        staff.setStation(station1);

        vehicle = new Vehicle();
        vehicle.setVehicleId(10);
        vehicle.setStation(station1);
        vehicle.setBatteryLevel(new BigDecimal("80"));
        vehicle.setStatus(VehicleStatus.AVAILABLE);

        contract = new Contract();
        contract.setContractId(50);
        contract.setStation(station1);
        contract.setVehicle(vehicle);
        contract.setStatus(ContractStatus.PENDING);
    }

    @Test
    void signContract_succeeds_forValidContractAtStaffStation() {
        when(userRepository.findById(2)).thenReturn(Optional.of(staff));
        when(contractRepository.findById(50)).thenReturn(Optional.of(contract));
        when(contractRepository.save(any(Contract.class))).thenAnswer(inv -> inv.getArgument(0));

        Contract signed = staffService.signContract(2, 50, "Nguyễn Thị Thùy", "Trần Văn Hùng");

        assertNotNull(signed);
        assertEquals(ContractStatus.ACTIVE, signed.getStatus());
        assertEquals("Nguyễn Thị Thùy", signed.getRenterSignature());
        assertEquals("Trần Văn Hùng", signed.getStaffSignature());
        assertEquals(VehicleStatus.RENTED, vehicle.getStatus());
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void signContract_throws_whenSignaturesBlank() {
        assertThrows(IllegalArgumentException.class,
                () -> staffService.signContract(2, 50, "   ", "Trần Văn Hùng"));
        assertThrows(IllegalArgumentException.class,
                () -> staffService.signContract(2, 50, "Nguyễn Thị Thùy", ""));
    }

    @Test
    void signContract_throws_whenContractCancelled() {
        contract.setStatus(ContractStatus.CANCELLED);
        when(userRepository.findById(2)).thenReturn(Optional.of(staff));
        when(contractRepository.findById(50)).thenReturn(Optional.of(contract));

        assertThrows(IllegalStateException.class,
                () -> staffService.signContract(2, 50, "Nguyễn Thị Thùy", "Trần Văn Hùng"));
    }

    @Test
    void signContract_throws_whenStaffStationDiffersFromContractStation() {
        contract.setStation(station2);
        when(userRepository.findById(2)).thenReturn(Optional.of(staff));
        when(contractRepository.findById(50)).thenReturn(Optional.of(contract));

        assertThrows(IllegalStateException.class,
                () -> staffService.signContract(2, 50, "Nguyễn Thị Thùy", "Trần Văn Hùng"));
    }

    @Test
    void createHandoverReport_succeeds_andUpdatesVehicleBatteryLevel() throws Exception {
        when(userRepository.findById(2)).thenReturn(Optional.of(staff));
        when(contractRepository.findById(50)).thenReturn(Optional.of(contract));
        when(vehicleRepository.findById(10)).thenReturn(Optional.of(vehicle));
        when(reportRepository.save(any(VehicleConditionReport.class))).thenAnswer(inv -> {
            VehicleConditionReport r = inv.getArgument(0);
            r.setReportId(7);
            return r;
        });

        VehicleConditionReport report = staffService.createHandoverReport(
                2, 50, 10, new BigDecimal("92"), "Xe tốt, không trầy xước", null, "PRE_RENTAL"
        );

        assertNotNull(report);
        assertEquals(ReportType.PRE_RENTAL, report.getReportType());
        assertEquals(new BigDecimal("92"), vehicle.getBatteryLevel());
        verify(vehicleRepository).save(vehicle);
        verify(reportRepository).save(any(VehicleConditionReport.class));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void createHandoverReport_throws_whenBatteryOrReportTypeInvalid() {
        assertThrows(IllegalArgumentException.class, () ->
                staffService.createHandoverReport(2, 50, 10, new BigDecimal("-1"), null, null, "PRE_RENTAL"));
        assertThrows(IllegalArgumentException.class, () ->
                staffService.createHandoverReport(2, 50, 10, new BigDecimal("105"), null, null, "PRE_RENTAL"));
        assertThrows(IllegalArgumentException.class, () ->
                staffService.createHandoverReport(2, 50, 10, new BigDecimal("85"), null, null, "UNKNOWN_TYPE"));
    }

    @Test
    void createHandoverReport_throws_whenVehicleDoesNotMatchContract() {
        Vehicle otherVehicle = new Vehicle();
        otherVehicle.setVehicleId(99);
        otherVehicle.setStation(station1);

        when(userRepository.findById(2)).thenReturn(Optional.of(staff));
        when(contractRepository.findById(50)).thenReturn(Optional.of(contract));
        when(vehicleRepository.findById(99)).thenReturn(Optional.of(otherVehicle));

        assertThrows(IllegalArgumentException.class, () ->
                staffService.createHandoverReport(2, 50, 99, new BigDecimal("85"), null, null, "PRE_RENTAL"));
    }
}
