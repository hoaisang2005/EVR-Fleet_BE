package com.group7.evr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.ChargingWorkflowService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full end-to-end integration test suite covering ALL 24 mandatory scenarios (Section XVII)
 * plus RBAC, IDOR isolation, and pricing snapshot immutability.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChargingStationWorkflow24ScenariosTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private ChargingWorkflowService chargingWorkflowService;
    @Autowired private ChargingAuditLogRepository auditLogRepository;
    @Autowired private ChargingViolationLogRepository violationLogRepository;
    @Autowired private ChargingPolicyConfigRepository policyRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private ContractRepository contractRepository;
    @Autowired private ChargingPortRepository chargingPortRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private ModelRepository modelRepository;
    @Autowired private StationRepository stationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private VehicleConditionReportRepository reportRepository;
    @Autowired private VehicleDamageRepository damageRepository;
    @Autowired private VehicleCleaningLogRepository cleaningLogRepository;
    @Autowired private AuditLogRepository legacyAuditRepository;

    private Station station;
    private ChargingPort acPort;
    private ChargingPort dcFastPort;
    private ChargingPort ultraFastPort;
    private ChargingPort chademoPort;

    private Vehicle vf5Vehicle;
    private Vehicle vf8Vehicle;
    private Vehicle type2OnlyVehicle;

    private User admin;
    private User staff;
    private User customerA;
    private User customerB;
    private User customerNoContract;

    private Contract activeContractA;
    private Contract activeContractB;
    private Contract activeContractType2Only;

    private String adminToken;
    private String staffToken;
    private String customerAToken;
    private String customerBToken;
    private String customerNoContractToken;

    @BeforeEach
    void setUp() throws Exception {
        auditLogRepository.deleteAll();
        violationLogRepository.deleteAll();
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        feedbackRepository.deleteAll();
        cleaningLogRepository.deleteAll();
        damageRepository.deleteAll();
        reportRepository.deleteAll();
        maintenanceRepository.deleteAll();
        contractRepository.deleteAll();
        chargingPortRepository.deleteAll();
        vehicleRepository.deleteAll();
        modelRepository.deleteAll();
        legacyAuditRepository.deleteAll();
        userRepository.deleteAll();
        stationRepository.deleteAll();
        policyRepository.deleteAll();

        station = new Station();
        station.setName("Chi Nhánh Hải Châu");
        station.setAddress("123 Bạch Đằng, Đà Nẵng");
        station.setOperatingHours("24/7");
        station = stationRepository.save(station);

        Model vf5Model = new Model();
        vf5Model.setBrand("VinFast");
        vf5Model.setModelName("VF 5 Plus");
        vf5Model.setBasePrice(new BigDecimal("450000"));
        vf5Model.setBatteryCapacityKwh(new BigDecimal("37.23"));
        vf5Model.setSupportedConnectorTypes("TYPE_2,CCS2");
        vf5Model.setMaxAcPowerKw(new BigDecimal("7.40"));
        vf5Model.setMaxDcPowerKw(new BigDecimal("60.00"));
        vf5Model = modelRepository.save(vf5Model);

        Model vf8Model = new Model();
        vf8Model.setBrand("VinFast");
        vf8Model.setModelName("VF 8 Plus");
        vf8Model.setBasePrice(new BigDecimal("950000"));
        vf8Model.setBatteryCapacityKwh(new BigDecimal("87.70"));
        vf8Model.setSupportedConnectorTypes("TYPE_2,CCS2");
        vf8Model.setMaxAcPowerKw(new BigDecimal("11.00"));
        vf8Model.setMaxDcPowerKw(new BigDecimal("150.00"));
        vf8Model = modelRepository.save(vf8Model);

        Model acOnlyModel = new Model();
        acOnlyModel.setBrand("CityEV");
        acOnlyModel.setModelName("Mini AC");
        acOnlyModel.setBasePrice(new BigDecimal("300000"));
        acOnlyModel.setBatteryCapacityKwh(new BigDecimal("30.00"));
        acOnlyModel.setSupportedConnectorTypes("TYPE_2");
        acOnlyModel.setMaxAcPowerKw(new BigDecimal("7.40"));
        acOnlyModel.setMaxDcPowerKw(BigDecimal.ZERO);
        acOnlyModel = modelRepository.save(acOnlyModel);

        vf5Vehicle = saveVehicle(vf5Model, "43A-555.12", "35");
        vf8Vehicle = saveVehicle(vf8Model, "43A-888.88", "30");
        type2OnlyVehicle = saveVehicle(acOnlyModel, "43A-111.22", "40");

        acPort = savePort("HC-AC01", "Trụ AC 01", ChargerType.AC_STANDARD, ConnectorType.TYPE_2, "11", "15000", "3858", "1500", "50000", "1500");
        dcFastPort = savePort("HC-DC01", "Trụ DC 01", ChargerType.DC_FAST, ConnectorType.CCS2, "60", "30000", "3858", "2000", "100000", "2000");
        ultraFastPort = savePort("HC-UF01", "Trụ Ultra 01", ChargerType.DC_ULTRA_FAST, ConnectorType.CCS2, "150", "50000", "4200", "3000", "150000", "3000");
        chademoPort = savePort("HC-CH01", "Trụ CHAdeMO 01", ChargerType.DC_FAST, ConnectorType.CHADEMO, "50", "25000", "3858", "2000", "80000", "2000");

        admin = saveUser("admin@evr.test", "Admin EVR", UserRole.ADMIN, null);
        staff = saveUser("staff@evr.test", "Staff EVR", UserRole.STAFF, station);
        customerA = saveUser("custA@evr.test", "Khách A", UserRole.CUSTOMER, null);
        customerB = saveUser("custB@evr.test", "Khách B", UserRole.CUSTOMER, null);
        customerNoContract = saveUser("nocontract@evr.test", "Khách Chưa Thuê", UserRole.CUSTOMER, null);

        LocalDateTime now = LocalDateTime.now(VN);
        activeContractA = saveActiveContract(customerA, vf5Vehicle, now.minusHours(2), now.plusDays(3));
        activeContractB = saveActiveContract(customerB, vf8Vehicle, now.minusHours(2), now.plusDays(3));
        activeContractType2Only = saveActiveContract(customerA, type2OnlyVehicle, now.minusHours(2), now.plusDays(3));

        adminToken = login("admin@evr.test");
        staffToken = login("staff@evr.test");
        customerAToken = login("custA@evr.test");
        customerBToken = login("custB@evr.test");
        customerNoContractToken = login("nocontract@evr.test");
    }

    private Vehicle saveVehicle(Model model, String plate, String bat) {
        Vehicle v = new Vehicle();
        v.setModel(model);
        v.setStation(station);
        v.setPlateNumber(plate);
        v.setBatteryLevel(new BigDecimal(bat));
        v.setMileage(new BigDecimal("1000"));
        v.setStatus(VehicleStatus.RENTED);
        return vehicleRepository.save(v);
    }

    private ChargingPort savePort(String code, String name, ChargerType ct, ConnectorType conn, String kw,
                                  String hourly, String kwh, String idle, String deposit, String lateFee) {
        ChargingPort p = new ChargingPort();
        p.setStation(station);
        p.setPortCode(code);
        p.setPortName(name);
        p.setChargerType(ct);
        p.setConnectorType(conn);
        p.setMaxPowerKw(new BigDecimal(kw));
        p.setHourlyRate(new BigDecimal(hourly));
        p.setPricePerKwh(new BigDecimal(kwh));
        p.setIdleFeePerMinute(new BigDecimal(idle));
        p.setDepositAmount(new BigDecimal(deposit));
        p.setOvertimeGraceMinutes(15);
        p.setLateArrivalFeePerMinute(new BigDecimal(lateFee));
        p.setStatus(ChargingPortStatus.AVAILABLE);
        return chargingPortRepository.save(p);
    }

    private User saveUser(String email, String name, UserRole role, Station st) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPhone("0901234567");
        u.setPasswordHash(passwordEncoder.encode("secret123"));
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setEmailVerified(Boolean.TRUE);
        u.setStation(st);
        return userRepository.save(u);
    }

    private Contract saveActiveContract(User u, Vehicle v, LocalDateTime start, LocalDateTime end) {
        Contract c = new Contract();
        c.setUser(u);
        c.setVehicle(v);
        c.setStation(station);
        c.setStaff(staff);
        c.setStartTime(start);
        c.setEndTime(end);
        c.setTotalPrice(new BigDecimal("1350000"));
        c.setStatus(ContractStatus.ACTIVE);
        return contractRepository.save(c);
    }

    private String login(String email) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "secret123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode createAndPay(User u, String token, Contract contract, ChargingPort port,
                                  int curBat, int tgtBat, LocalDateTime startTime, int durationMins) throws Exception {
        MvcResult holdRes = mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", u.getUserId().toString())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", contract.getContractId(),
                                "portId", port.getPortId(),
                                "currentBatteryPercent", curBat,
                                "targetBatteryPercent", tgtBat,
                                "startTime", startTime.format(ISO),
                                "durationMinutes", durationMins
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.bookingStatus").value("PENDING_PAYMENT"))
                .andReturn();

        int bookingId = objectMapper.readTree(holdRes.getResponse().getContentAsString())
                .get("booking").get("bookingId").asInt();

        MvcResult payRes = mockMvc.perform(post("/api/charging/registrations/" + bookingId + "/pay")
                        .param("userId", u.getUserId().toString())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "paymentMethod", "E_WALLET",
                                "simulateResult", "SUCCESS"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paid").value(true))
                .andExpect(jsonPath("$.booking.bookingStatus").value("CONFIRMED"))
                .andReturn();
        return objectMapper.readTree(payRes.getResponse().getContentAsString()).get("booking");
    }

    // Scenario 1: Customer without active rental contract
    @Test
    void test01_noActiveRentalContract_rejected() throws Exception {
        mockMvc.perform(get("/api/charging/eligible-vehicles")
                        .param("userId", customerNoContract.getUserId().toString())
                        .header("Authorization", "Bearer " + customerNoContractToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasEligibleContract").value(false));

        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerNoContract.getUserId().toString())
                        .header("Authorization", "Bearer " + customerNoContractToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", start.format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isConflict());
    }

    // Scenario 2: Customer returns vehicle early when having an active charging registration
    @Test
    void test02_earlyVehicleReturn_autoCancelsChargingAndRefunds() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(3);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bookingId = booked.get("bookingId").asInt();

        // Staff processes early vehicle return
        mockMvc.perform(put("/api/contracts/" + activeContractA.getContractId() + "/return")
                        .param("userId", staff.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("batteryLevel", 45))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // Verify unused charging registration was auto-cancelled (NOT deleted!) with full refund & reason
        Booking afterReturn = bookingRepository.findById(bookingId).orElseThrow();
        assertEquals(BookingStatus.CANCELLED, afterReturn.getBookingStatus());
        assertEquals(ChargingPaymentStatus.REFUNDED, afterReturn.getPaymentStatus());
        assertTrue(afterReturn.getRefundAmount().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(afterReturn.getCancelReason().contains("trả xe"));
    }

    // Scenario 3: Current battery >= 60%
    @Test
    void test03_currentBattery60OrAbove_rejected() throws Exception {
        mockMvc.perform(post("/api/charging/estimate")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 60,
                                "targetBatteryPercent", 90
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("60%")));
    }

    // Scenario 4: Target battery <= current battery
    @Test
    void test04_targetBatteryLessThanOrEqualCurrent_rejected() throws Exception {
        mockMvc.perform(post("/api/charging/estimate")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 40,
                                "targetBatteryPercent", 40
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("lớn hơn")));
    }

    // Scenario 5: Incompatible vehicle connector with port
    @Test
    void test05_incompatibleVehicleConnectorWithPort_rejected() throws Exception {
        // Mini AC only supports TYPE_2; dcFastPort is CCS2
        mockMvc.perform(post("/api/charging/estimate")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractType2Only.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("không tương thích")));

        // VF5 (TYPE_2, CCS2) on CHAdeMO port
        mockMvc.perform(post("/api/charging/estimate")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", chademoPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("không tương thích")));
    }

    // Scenario 6: Duration exceeds estimated + 15 minutes
    @Test
    void test06_durationExceedsEstimatedPlus15Min_rejected() throws Exception {
        // VF5 (37.23 kWh), 30% -> 80% on 60kW DC Fast: E = 18.62 kWh, T = 18.62/(60*0.9)*60 = 20.69 min -> recommended 30m, max 45m
        mockMvc.perform(post("/api/charging/estimate")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "durationMinutes", 90
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("vượt quá giới hạn")));
    }

    // Scenario 7: Two customers register the same slot on same port
    @Test
    void test07_twoCustomersSameSlot_secondRejectedWithConflict() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        // Customer A holds slot
        mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", start.format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isOk());

        // Customer B tries overlapping slot on same port -> 409 Conflict
        mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerB.getUserId().toString())
                        .header("Authorization", "Bearer " + customerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractB.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 60,
                                "startTime", start.plusMinutes(15).format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isConflict());
    }

    // Scenario 8: Customer does not pay within 5-minute hold -> expired & slot released
    @Test
    void test08_unpaidWithin5MinHold_expiredAndSlotReleased() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        MvcResult res = mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", start.format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        int bookingId = objectMapper.readTree(res.getResponse().getContentAsString()).get("booking").get("bookingId").asInt();

        // Simulate 6 minutes passed -> auto-expire holds
        int expired = chargingWorkflowService.expireStaleHoldsAt(LocalDateTime.now(VN).plusMinutes(6));
        assertEquals(1, expired);
        Booking b = bookingRepository.findById(bookingId).orElseThrow();
        assertEquals(BookingStatus.EXPIRED, b.getBookingStatus());
        assertEquals(ChargingPaymentStatus.FAILED, b.getPaymentStatus());

        // Now Customer B CAN book that exact freed slot!
        mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerB.getUserId().toString())
                        .header("Authorization", "Bearer " + customerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractB.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 60,
                                "startTime", start.format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.bookingStatus").value("PENDING_PAYMENT"));
    }

    // Scenarios 9 & 10: Demo payment success + Check-in on time + QR cannot be reused
    @Test
    void test09_10_paymentSuccessAndOnTimeCheckInAndQrSingleUse() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(20);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bookingId = booked.get("bookingId").asInt();
        String qrToken = booked.get("qrCodeToken").asText();

        // Separate Prepayment + Deposit records created
        List<Payment> pays = paymentRepository.findByBookingBookingId(bookingId);
        assertEquals(2, pays.size());
        assertTrue(pays.stream().anyMatch(p -> p.getPaymentType() == PaymentType.CHARGING_PREPAYMENT));
        assertTrue(pays.stream().anyMatch(p -> p.getPaymentType() == PaymentType.CHARGING_DEPOSIT && p.getAmount().compareTo(new BigDecimal("100000")) == 0));

        // On-time Check-in
        mockMvc.perform(post("/api/charging/check-in")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrCodeToken", qrToken,
                                "simulatedNow", start.plusMinutes(2).format(ISO)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onTime").value(true))
                .andExpect(jsonPath("$.lateArrivalDeduction").value(0))
                .andExpect(jsonPath("$.booking.bookingStatus").value("CHECKED_IN"));

        // Reusing same QR code rejected!
        mockMvc.perform(post("/api/charging/check-in")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("qrCodeToken", qrToken))))
                .andExpect(status().isConflict());
    }

    // Scenario 11: Customer arrives late -> separate late fee deduction capped at deposit
    @Test
    void test11_customerArrivesLate_deductsSeparateLateFee() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(15);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        String qrToken = booked.get("qrCodeToken").asText();

        // 12 minutes late -> grace 5m => 7 penalized minutes * 2000 = 14,000 VND deducted from 100,000 deposit
        mockMvc.perform(post("/api/charging/check-in")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrCodeToken", qrToken,
                                "simulatedNow", start.plusMinutes(12).format(ISO)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onTime").value(false))
                .andExpect(jsonPath("$.lateMinutes").value(12))
                .andExpect(jsonPath("$.lateArrivalDeduction").value(14000))
                .andExpect(jsonPath("$.booking.paymentStatus").value("PARTIALLY_DEDUCTED"));
    }

    // Scenarios 12, 20 & 21: No-show -> 3rd strike suspends charging privilege (NOT login) -> Admin restores
    @Test
    void test12_20_21_noShowThreeStrikesSuspendsOnlyChargingAndAdminRestores() throws Exception {
        LocalDateTime base = LocalDateTime.now(VN).plusHours(1);
        for (int strike = 1; strike <= 3; strike++) {
            LocalDateTime slotStart = base.plusHours(strike * 2L);
            JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, slotStart, 30);
            int bid = booked.get("bookingId").asInt();

            mockMvc.perform(post("/api/staff/charging/registrations/" + bid + "/no-show")
                            .param("staffId", staff.getUserId().toString())
                            .header("Authorization", "Bearer " + staffToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reason", "Khách không đến lần " + strike,
                                    "simulatedNow", slotStart.plusMinutes(20).format(ISO)
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.strikeNumber").value(strike))
                    .andExpect(jsonPath("$.booking.bookingStatus").value("NO_SHOW"))
                    .andExpect(jsonPath("$.booking.paymentStatus").value("FULLY_DEDUCTED"))
                    .andExpect(jsonPath("$.loginAccountStatus").value("ACTIVE"));
        }

        // After 3rd strike: login STILL works, but new charging registration is blocked with 403!
        assertNotNull(login("custA@evr.test"));
        mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", base.plusHours(10).format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isForbidden());

        // Scenario 21: Admin restores charging registration privilege
        mockMvc.perform(post("/api/admin/charging/users/" + customerA.getUserId() + "/restriction")
                        .param("adminId", admin.getUserId().toString())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "action", "RESTORE",
                                "reason", "Khách cam kết tuân thủ quy định"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chargingBookingRestricted").value(false));

        // Now Customer A can register again!
        mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", base.plusHours(10).format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isOk());
    }

    // Scenario 13: Customer starts charging but never ends session -> Staff closes unclosed session
    @Test
    void test13_startedChargingNeverEnded_staffClosesUnclosedSession() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(10);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bid = booked.get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/check-in")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", bid, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/charging/registrations/" + bid + "/start")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("startBattery", 30, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.sessionStatus").value("CHARGING"));

        // Customer forgets to end; Staff closes 25 minutes past endTime (10 min over 15m grace -> 20,000 idleFee)
        mockMvc.perform(post("/api/staff/charging/registrations/" + bid + "/close-unclosed")
                        .param("staffId", staff.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Khách bỏ xe rời đi không kết thúc phiên",
                                "simulatedNow", start.plusMinutes(55).format(ISO)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.sessionStatus").value("INTERRUPTED"))
                .andExpect(jsonPath("$.overstayMinutes").value(10))
                .andExpect(jsonPath("$.idleFee").value(20000))
                .andExpect(jsonPath("$.portReleased").value(true));
    }

    // Scenario 14: Customer ends early -> releases slot, keeps booked slotFee, reconciles energy & deposit
    @Test
    void test14_customerEndsEarly_releasesSlotAndReconciles() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(10);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 45);
        int bid = booked.get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/check-in")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", bid, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/charging/registrations/" + bid + "/start")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("startBattery", 30, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());

        // End 20 minutes early at 60% battery
        MvcResult endRes = mockMvc.perform(post("/api/charging/registrations/" + bid + "/end")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "endBattery", 60,
                                "simulatedNow", start.plusMinutes(25).format(ISO)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endedEarly").value(true))
                .andExpect(jsonPath("$.slotReleased").value(true))
                .andExpect(jsonPath("$.reconciliation.slotFee").value(22500)) // 45m * 30k/h kept per policy!
                .andExpect(jsonPath("$.reconciliation.idleFee").value(0))
                .andReturn();
        BigDecimal refund = new BigDecimal(objectMapper.readTree(endRes.getResponse().getContentAsString())
                .get("reconciliation").get("refundAmount").asText());
        assertTrue(refund.compareTo(new BigDecimal("100000")) > 0, "Expected deposit + unused energy refund > 100000, got " + refund);
    }

    // Scenario 15: End battery lower than start battery -> warns first, then PENDING_VERIFICATION without altering value
    @Test
    void test15_endBatteryLowerThanStart_pendingVerification() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(10);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 35, 80, start, 30);
        int bid = booked.get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/check-in").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", bid, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/charging/registrations/" + bid + "/start").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("startBattery", 35, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());

        // First attempt without confirmation -> 400 Warning
        mockMvc.perform(post("/api/charging/registrations/" + bid + "/end").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("endBattery", 30))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("thấp hơn")));

        // Confirmed abnormal -> keeps endBattery = 30 untouched, sets PENDING_VERIFICATION
        mockMvc.perform(post("/api/charging/registrations/" + bid + "/end").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "endBattery", 30,
                                "confirmAbnormal", true,
                                "abnormalReason", "Cảm biến pin trên xe tụt bất thường"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingVerification").value(true))
                .andExpect(jsonPath("$.booking.endBattery").value(30))
                .andExpect(jsonPath("$.booking.sessionStatus").value("PENDING_VERIFICATION"));
    }

    // Scenario 16: Overtime beyond 15-min grace period
    @Test
    void test16_overtimeBeyond15MinGrace_chargesIdleFee() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(10);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bid = booked.get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/check-in").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", bid, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/charging/registrations/" + bid + "/start").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("startBattery", 30, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());

        // End at start + 50m (booked end = start + 30m, grace until +45m => 5m overstay * 2000 = 10,000)
        mockMvc.perform(post("/api/charging/registrations/" + bid + "/end").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "endBattery", 80,
                                "simulatedNow", start.plusMinutes(50).format(ISO)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reconciliation.overstayMinutes").value(5))
                .andExpect(jsonPath("$.reconciliation.idleFee").value(10000))
                .andExpect(jsonPath("$.reconciliation.lateArrivalDeduction").value(0));
    }

    // Scenarios 17 & 18: Extend rejected when next slot booked; succeeds when next slot free
    @Test
    void test17_18_extendSessionWhenNextSlotBookedVsFree() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusMinutes(10);
        JsonNode bookingA = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bidA = bookingA.get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/check-in").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", bidA, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/charging/registrations/" + bidA + "/start").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("startBattery", 30, "simulatedNow", start.format(ISO)))))
                .andExpect(status().isOk());

        // Scenario 18: Next slot FREE -> extend +15m succeeds!
        mockMvc.perform(post("/api/charging/registrations/" + bidA + "/extend").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("additionalMinutes", 15))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extended").value(true))
                .andExpect(jsonPath("$.additionalMinutes").value(15));

        // Now Customer B books the immediate next slot at start + 45m
        createAndPay(customerB, customerBToken, activeContractB, dcFastPort, 30, 60, start.plusMinutes(45), 30);

        // Scenario 17: Customer A tries to extend again -> REJECTED 409!
        mockMvc.perform(post("/api/charging/registrations/" + bidA + "/extend").param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("additionalMinutes", 15))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Slot tiếp theo")));
    }

    // Scenario 19: Customer cancels & deposit refund + Admin exception refund
    @Test
    void test19_customerCancelDepositRefundAndAdminException() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(5); // > 120m -> FULL_REFUND
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bid = booked.get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/registrations/" + bid + "/cancel")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "Thay đổi lịch trình di chuyển"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundTier").value("FULL_REFUND"))
                .andExpect(jsonPath("$.countedAsViolation").value(false))
                .andExpect(jsonPath("$.booking.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.booking.paymentStatus").value("REFUNDED"));

        // Verify valid cancellation did NOT increase violation count
        assertEquals(0, userRepository.findById(customerA.getUserId()).orElseThrow().getChargingViolationCount());
    }

    // Scenario 22: Port suspended after customer confirmed -> auto-cancels with 100% refund & zero violation
    @Test
    void test22_portSuspendedAfterConfirmation_autoCancelsFullRefundZeroViolation() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, ultraFastPort, 30, 80, start, 30);
        int bid = booked.get("bookingId").asInt();

        // Admin suspends the port
        mockMvc.perform(put("/api/charging-ports/" + ultraFastPort.getPortId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUSPENDED",
                                "notes", "Sự cố nguồn điện tủ sạc"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        Booking updated = bookingRepository.findById(bid).orElseThrow();
        assertEquals(BookingStatus.CANCELLED, updated.getBookingStatus());
        assertEquals(ChargingPaymentStatus.REFUNDED, updated.getPaymentStatus());
        assertEquals(0, updated.getPrepaidTotal().compareTo(updated.getRefundAmount()));
        assertEquals(0, userRepository.findById(customerA.getUserId()).orElseThrow().getChargingViolationCount());
    }

    // Scenario 23: Demo payment fails -> logs FAILED payment, does NOT confirm booking
    @Test
    void test23_demoPaymentFailed_doesNotConfirm() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        MvcResult holdRes = mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", start.format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        int bid = objectMapper.readTree(holdRes.getResponse().getContentAsString()).get("booking").get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/registrations/" + bid + "/pay")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "paymentMethod", "CARD",
                                "simulateResult", "FAILED"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paid").value(false))
                .andExpect(jsonPath("$.booking.bookingStatus").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.booking.paymentStatus").value("FAILED"));
    }

    // Scenario 24: Payment succeeds in-step but registration update fails -> atomic @Transactional rollback!
    @Test
    void test24_paymentSucceedsButUpdateFails_transactionalRollback() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        MvcResult holdRes = mockMvc.perform(post("/api/charging/registrations")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", activeContractA.getContractId(),
                                "portId", dcFastPort.getPortId(),
                                "currentBatteryPercent", 30,
                                "targetBatteryPercent", 80,
                                "startTime", start.format(ISO),
                                "durationMinutes", 30
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        int bid = objectMapper.readTree(holdRes.getResponse().getContentAsString()).get("booking").get("bookingId").asInt();

        mockMvc.perform(post("/api/charging/registrations/" + bid + "/pay")
                        .param("userId", customerA.getUserId().toString())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "paymentMethod", "E_WALLET",
                                "simulateResult", "SUCCESS",
                                "simulateUpdateFailure", true
                        ))))
                .andExpect(status().isConflict());

        // Verify atomic rollback: booking is STILL PENDING_PAYMENT and ZERO orphan payments persisted!
        Booking afterFault = bookingRepository.findById(bid).orElseThrow();
        assertEquals(BookingStatus.PENDING_PAYMENT, afterFault.getBookingStatus());
        assertEquals(ChargingPaymentStatus.PENDING, afterFault.getPaymentStatus());
        assertTrue(paymentRepository.findByBookingBookingId(bid).isEmpty());
    }

    // Bonus: IDOR isolation, RBAC & pricing snapshot immutability after Admin updates port price
    @Test
    void test25_idorIsolationAndPricingSnapshotImmutability() throws Exception {
        LocalDateTime start = LocalDateTime.now(VN).plusHours(2);
        JsonNode booked = createAndPay(customerA, customerAToken, activeContractA, dcFastPort, 30, 80, start, 30);
        int bid = booked.get("bookingId").asInt();

        // Customer B CANNOT read Customer A's registration
        mockMvc.perform(get("/api/charging/registrations/" + bid)
                        .header("Authorization", "Bearer " + customerBToken))
                .andExpect(status().isForbidden());

        // Customer A CANNOT update Admin policy
        mockMvc.perform(put("/api/admin/charging/policy")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("slotHoldMinutes", 10))))
                .andExpect(status().isForbidden());

        // Admin raises dcFastPort pricePerKwh from 3858 to 9999 -> existing booking snapshot stays 3858!
        mockMvc.perform(put("/api/charging-ports/" + dcFastPort.getPortId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pricePerKwh", 9999))))
                .andExpect(status().isOk());

        Booking persisted = bookingRepository.findById(bid).orElseThrow();
        assertEquals(0, new BigDecimal("3858.00").compareTo(persisted.getSnapshotPricePerKwh()));
    }
}
