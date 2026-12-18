package com.group7.evr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack Spring Boot MockMvc Auto-Test Suite (H2 in-memory DB + real JwtAuthFilter).
 * Covers Auth/JWT RBAC, Direct Vehicle Rental Contracts, Charging Station Ports & Bookings,
 * Staff Maintenance lifecycle, Unified Payments, and all Admin Analytics/Management APIs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FullEndToEndAutoTest {

    private static final DateTimeFormatter ISO_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private StationRepository stationRepository;
    @Autowired private ModelRepository modelRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ChargingPortRepository chargingPortRepository;
    @Autowired private ContractRepository contractRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private VehicleConditionReportRepository reportRepository;
    @Autowired private VehicleDamageRepository vehicleDamageRepository;
    @Autowired private VehicleCleaningLogRepository cleaningLogRepository;
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private CustomerRiskFlagRepository customerRiskFlagRepository;
    @Autowired private StaffScheduleRepository staffScheduleRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @MockitoBean private EmailService emailService;

    private Station station1;
    private Station station2;
    private Model vf8Model;
    private Vehicle vehicle1;
    private User adminUser;
    private User staffUser;
    private User customerUser;
    private String adminToken;
    private String staffToken;
    private String customerToken;

    @BeforeEach
    void setUp() throws Exception {
        // Clean in FK-safe order
        paymentRepository.deleteAll();
        feedbackRepository.deleteAll();
        vehicleDamageRepository.deleteAll();
        cleaningLogRepository.deleteAll();
        reportRepository.deleteAll();
        maintenanceRepository.deleteAll();
        bookingRepository.deleteAll();
        contractRepository.deleteAll();
        chargingPortRepository.deleteAll();
        customerRiskFlagRepository.deleteAll();
        staffScheduleRepository.deleteAll();
        auditLogRepository.deleteAll();
        vehicleRepository.deleteAll();
        userRepository.deleteAll();
        modelRepository.deleteAll();
        stationRepository.deleteAll();

        station1 = new Station();
        station1.setName("Chi Nhanh Hai Chau");
        station1.setAddress("123 Bach Dang, Da Nang");
        station1.setOperatingHours("24/7");
        station1.setTotalSlots(0);
        station1.setAvailableSlots(0);
        station1 = stationRepository.save(station1);

        station2 = new Station();
        station2.setName("Chi Nhanh Son Tra");
        station2.setAddress("789 Ngo Quyen, Da Nang");
        station2.setOperatingHours("24/7");
        station2.setTotalSlots(0);
        station2.setAvailableSlots(0);
        station2 = stationRepository.save(station2);

        vf8Model = new Model();
        vf8Model.setBrand("VinFast");
        vf8Model.setModelName("VF 8 Plus");
        vf8Model.setVehicleType("SUV");
        vf8Model.setBasePrice(new BigDecimal("950000"));
        vf8Model = modelRepository.save(vf8Model);

        vehicle1 = new Vehicle();
        vehicle1.setModel(vf8Model);
        vehicle1.setStation(station1);
        vehicle1.setPlateNumber("43A-888.88");
        vehicle1.setBatteryLevel(new BigDecimal("95"));
        vehicle1.setMileage(new BigDecimal("1200"));
        vehicle1.setStatus(VehicleStatus.AVAILABLE);
        vehicle1 = vehicleRepository.save(vehicle1);

        adminUser = createUser("admin@evr.test", "Admin EVR", UserRole.ADMIN, null);
        staffUser = createUser("staff@evr.test", "Staff Hai Chau", UserRole.STAFF, station1);
        customerUser = createUser("customer@evr.test", "Customer EVR", UserRole.CUSTOMER, null);

        adminToken = loginAndExtractToken("admin@evr.test", "secret123");
        staffToken = loginAndExtractToken("staff@evr.test", "secret123");
        customerToken = loginAndExtractToken("customer@evr.test", "secret123");
    }

    private User createUser(String email, String name, UserRole role, Station station) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash(passwordEncoder.encode("secret123"));
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setEmailVerified(Boolean.TRUE);
        u.setStation(station);
        return userRepository.save(u);
    }

    private String loginAndExtractToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = root.get("token").asText();
        assertEquals(3, token.split("\\.").length, "JWT must have 3 dot-separated parts");
        return token;
    }

    @Test
    void test01_authJwtAndRbacProtection() throws Exception {
        // Public endpoint works without token
        mockMvc.perform(get("/api/stations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // Protected endpoint rejects missing token
        mockMvc.perform(get("/api/contracts/user").param("userId", customerUser.getUserId().toString()))
                .andExpect(status().isUnauthorized());

        // Protected endpoint rejects tampered token
        mockMvc.perform(get("/api/contracts/user")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        // Customer cannot access Admin or Staff routes
        mockMvc.perform(get("/api/admin/customers")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/staff/contracts/checkin-queue")
                        .param("staffId", staffUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Staff login preserves station info
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "staff@evr.test", "password", "secret123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.station.stationId").value(station1.getStationId()));
    }

    @Test
    void test02_directVehicleRentalContractLifecycleAndNoDuplicatePayment() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusHours(2).withSecond(0).withNano(0);
        LocalDateTime end = start.plusDays(2);

        String contractJson = objectMapper.writeValueAsString(Map.of(
                "vehicle", Map.of("vehicleId", vehicle1.getVehicleId()),
                "station", Map.of("stationId", station1.getStationId()),
                "startTime", start.format(ISO_MINUTE),
                "endTime", end.format(ISO_MINUTE)
        ));

        // 1. Customer creates Contract directly (no vehicle Booking)
        MvcResult createRes = mockMvc.perform(post("/api/contracts")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalPrice").value(1900000))
                .andReturn();

        int contractId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("contractId").asInt();

        // 2. Overlapping contract is rejected with 409 Conflict
        mockMvc.perform(post("/api/contracts")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractJson))
                .andExpect(status().isConflict());

        // 3a. Staff cannot sign/activate contract before scheduled startTime -> 409 Conflict
        mockMvc.perform(post("/api/staff/contracts/sign")
                        .param("staffId", staffUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", contractId,
                                "renterSignature", "Customer Signed",
                                "staffSignature", "Staff Signed"
                        ))))
                .andExpect(status().isConflict());

        // Advance contract startTime to now so pickup time is reached
        Contract cForSign = contractRepository.findById(contractId).orElseThrow();
        cForSign.setStartTime(LocalDateTime.now().minusMinutes(1));
        contractRepository.save(cForSign);

        // 3b. Staff e-signs contract directly once startTime is reached -> ACTIVE + vehicle RENTED
        mockMvc.perform(post("/api/staff/contracts/sign")
                        .param("staffId", staffUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", contractId,
                                "renterSignature", "Customer Signed",
                                "staffSignature", "Staff Signed"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertEquals(VehicleStatus.RENTED, vehicleRepository.findById(vehicle1.getVehicleId()).orElseThrow().getStatus());

        // 4. Staff submits real Return Inspection (POST_RENTAL report + battery update)
        mockMvc.perform(multipart("/api/contracts/" + contractId + "/return-inspection")
                        .param("userId", staffUser.getUserId().toString())
                        .param("batteryLevel", "68")
                        .param("damageDescription", "Xe nguyen ven, sach se")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportType").value("POST_RENTAL"))
                .andExpect(jsonPath("$.battery").value(68));

        // 5. Staff completes return -> COMPLETED + vehicle AVAILABLE + 1 unified Payment(RENTAL_CONTRACT)
        mockMvc.perform(put("/api/contracts/" + contractId + "/return")
                        .param("userId", staffUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("batteryLevel", 68))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertEquals(VehicleStatus.AVAILABLE, vehicleRepository.findById(vehicle1.getVehicleId()).orElseThrow().getStatus());
        // 1 auto-created DEPOSIT (now REFUNDED) + 1 RENTAL_CONTRACT (SUCCESS)
        var contractPayments = paymentRepository.findByContractContractId(contractId);
        assertEquals(2, contractPayments.size());
        assertEquals(1, contractPayments.stream().filter(p -> PaymentType.RENTAL_CONTRACT.equals(p.getPaymentType())).count());
        assertEquals(1, contractPayments.stream().filter(p -> PaymentType.DEPOSIT.equals(p.getPaymentType()) && PaymentStatus.REFUNDED.equals(p.getStatus())).count());

        // 6. Customer calling settlement afterwards does NOT create a duplicate Payment
        mockMvc.perform(post("/api/contracts/" + contractId + "/settlement")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("paymentMethod", "E_WALLET"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadySettled").value(true))
                .andExpect(jsonPath("$.remainingDue").value(0));

        assertEquals(2, paymentRepository.findByContractContractId(contractId).size());
    }

    @Test
    void test03_chargingStationPortAndBookingLifecycle() throws Exception {
        // 1. Admin creates ChargingPort -> syncs Station slots
        MvcResult portRes = mockMvc.perform(post("/api/charging-ports")
                        .param("stationId", station1.getStationId().toString())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "portCode", "HC-DC01",
                                "chargerType", "DC_FAST",
                                "connectorType", "CCS2",
                                "maxPowerKw", 60,
                                "hourlyRate", 30000,
                                "pricePerKwh", 3858,
                                "idleFeePerMinute", 2000
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portCode").value("HC-DC01"))
                .andExpect(jsonPath("$.hourlyRate").value(30000))
                .andReturn();

        int portId = objectMapper.readTree(portRes.getResponse().getContentAsString()).get("portId").asInt();

        Station syncedStation = stationRepository.findById(station1.getStationId()).orElseThrow();
        assertEquals(1, syncedStation.getTotalSlots());
        assertEquals(1, syncedStation.getAvailableSlots());

        // 2. Customer creates Charging Booking (1 hour -> estimatedPrice = 30000)
        LocalDateTime start = LocalDateTime.now().plusHours(1).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        String bookingPayload = objectMapper.writeValueAsString(Map.of(
                "stationId", station1.getStationId(),
                "portId", portId,
                "vehiclePlate", "43A-999.99",
                "startTime", start.format(ISO_MINUTE),
                "endTime", end.format(ISO_MINUTE),
                "notes", "Sac nhanh DC"
        ));

        MvcResult bookingRes = mockMvc.perform(post("/api/bookings")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.estimatedPrice").value(30000))
                .andReturn();

        int bookingId = objectMapper.readTree(bookingRes.getResponse().getContentAsString()).get("bookingId").asInt();

        // 3. Overlapping booking on same port rejected with 409 Conflict
        mockMvc.perform(post("/api/bookings")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingPayload))
                .andExpect(status().isConflict());

        // 4. Deleting port while booking is active is blocked with 409 Conflict
        mockMvc.perform(delete("/api/charging-ports/" + portId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // 5. Staff starts charging -> CHARGING + port OCCUPIED
        mockMvc.perform(put("/api/bookings/" + bookingId + "/start")
                        .param("staffId", staffUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("startBattery", 20))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CHARGING"));

        assertEquals(ChargingPortStatus.OCCUPIED, chargingPortRepository.findById(portId).orElseThrow().getStatus());

        // 6. Staff completes & meters 25 kWh -> COMPLETED + port AVAILABLE + unified Payment(CHARGING_BOOKING)
        mockMvc.perform(put("/api/bookings/" + bookingId + "/complete")
                        .param("staffId", staffUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "endBattery", 85,
                                "energyConsumedKwh", 25,
                                "paymentMethod", "VNPAY"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.bookingStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.payment.paymentType").value("CHARGING_BOOKING"))
                .andExpect(jsonPath("$.payment.status").value("SUCCESS"));

        assertEquals(ChargingPortStatus.AVAILABLE, chargingPortRepository.findById(portId).orElseThrow().getStatus());
    }

    @Test
    void test04_staffMaintenanceLifecycleAndAdminManagementApis() throws Exception {
        // 1. Staff creates maintenance -> vehicle transitions to MAINTENANCE
        MvcResult maintRes = mockMvc.perform(post("/api/staff/maintenance")
                        .param("staffId", staffUser.getUserId().toString())
                        .param("vehicleId", vehicle1.getVehicleId().toString())
                        .param("issue", "Kiem tra phanh")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn();

        int maintId = objectMapper.readTree(maintRes.getResponse().getContentAsString()).get("maintenanceId").asInt();
        assertEquals(VehicleStatus.MAINTENANCE, vehicleRepository.findById(vehicle1.getVehicleId()).orElseThrow().getStatus());

        // 2. Closing maintenance restores vehicle to AVAILABLE
        mockMvc.perform(put("/api/staff/maintenance/" + maintId)
                        .param("staffId", staffUser.getUserId().toString())
                        .param("status", "CLOSED")
                        .param("remarks", "Da thay ma phanh")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        assertEquals(VehicleStatus.AVAILABLE, vehicleRepository.findById(vehicle1.getVehicleId()).orElseThrow().getStatus());

        // 3. Admin flags customer & lists customers
        mockMvc.perform(post("/api/admin/customers/" + customerUser.getUserId() + "/flag")
                        .param("adminId", adminUser.getUserId().toString())
                        .param("reason", "Tra xe tre")
                        .param("riskScore", "6")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskScore").value(6));

        mockMvc.perform(get("/api/admin/customers")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].riskFlags", hasSize(1)));

        // 4. Admin staff performance & schedule creation + overlap rejection
        mockMvc.perform(get("/api/admin/staff/" + staffUser.getUserId() + "/performance")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMaintenance").value(1));

        mockMvc.perform(post("/api/admin/staff/schedule")
                        .param("staffId", staffUser.getUserId().toString())
                        .param("stationId", station1.getStationId().toString())
                        .param("shiftStart", "2026-12-15T07:00")
                        .param("shiftEnd", "2026-12-15T15:00")
                        .param("shiftType", "Morning")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shiftType").value("Morning"));

        // Overlapping shift rejected
        mockMvc.perform(post("/api/admin/staff/schedule")
                        .param("staffId", staffUser.getUserId().toString())
                        .param("stationId", station1.getStationId().toString())
                        .param("shiftStart", "2026-12-15T12:00")
                        .param("shiftEnd", "2026-12-15T20:00")
                        .param("shiftType", "Afternoon")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // 5. Admin reports & unified payments work with stationId=null
        mockMvc.perform(get("/api/admin/reports/utilization").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalVehicles").value(1));

        mockMvc.perform(get("/api/admin/reports/forecast").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demandBySegment", hasSize(2)));

        mockMvc.perform(get("/api/admin/payments").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void test05_unifiedFeedbackAndDepositPaymentMerge() throws Exception {
        // 1. Create a direct rental contract
        LocalDateTime start = LocalDateTime.now().plusHours(2).withSecond(0).withNano(0);
        LocalDateTime end = start.plusDays(1);
        MvcResult cRes = mockMvc.perform(post("/api/contracts")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "vehicle", Map.of("vehicleId", vehicle1.getVehicleId()),
                                "station", Map.of("stationId", station1.getStationId()),
                                "startTime", start.format(ISO_MINUTE),
                                "endTime", end.format(ISO_MINUTE)
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        int contractId = objectMapper.readTree(cRes.getResponse().getContentAsString()).get("contractId").asInt();
        Contract savedContract = contractRepository.findById(contractId).orElseThrow();

        // 2. Contract creation automatically recorded a HELD DEPOSIT in unified Payment table
        Payment deposit = paymentRepository.findByContractContractId(contractId).stream()
                .filter(p -> PaymentType.DEPOSIT.equals(p.getPaymentType()))
                .findFirst()
                .orElseThrow();
        assertEquals(PaymentStatus.HELD, deposit.getStatus());

        // Admin filter by paymentType=DEPOSIT works
        mockMvc.perform(get("/api/admin/payments")
                        .param("paymentType", "DEPOSIT")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("HELD"));

        // 3. Advance startTime to pickup time, then check-in & return vehicle -> HELD deposit automatically becomes REFUNDED
        savedContract.setStartTime(LocalDateTime.now().minusMinutes(1));
        contractRepository.save(savedContract);

        mockMvc.perform(put("/api/contracts/" + contractId + "/checkin")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("userId", staffUser.getUserId()))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/contracts/" + contractId + "/return")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("staffId", staffUser.getUserId(), "batteryLevel", 80))))
                .andExpect(status().isOk());

        Payment refreshedDeposit = paymentRepository.findById(deposit.getPaymentId()).orElseThrow();
        assertEquals(PaymentStatus.REFUNDED, refreshedDeposit.getStatus());
        assertNotNull(refreshedDeposit.getRefundDate());

        // 4. Unified Feedback table: submit 1 REVIEW + 1 COMPLAINT on same contract
        mockMvc.perform(post("/api/feedback")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contract", Map.of("contractId", contractId),
                                "category", "SERVICE",
                                "stars", 5,
                                "comment", "Dich vu tot"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("REVIEW"));

        MvcResult compRes = mockMvc.perform(post("/api/complaints")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contract", Map.of("contractId", contractId),
                                "issueDescription", "Can ve sinh ghe sau"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("COMPLAINT"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.complaintId").isNumber())
                .andExpect(jsonPath("$.issueDescription").value("Can ve sinh ghe sau"))
                .andReturn();
        int complaintId = objectMapper.readTree(compRes.getResponse().getContentAsString()).get("feedbackId").asInt();

        // Separate listing: /feedback/user only returns REVIEW; /complaints/user only returns COMPLAINT
        mockMvc.perform(get("/api/feedback/user")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("REVIEW"));

        mockMvc.perform(get("/api/complaints/user")
                        .param("userId", customerUser.getUserId().toString())
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("COMPLAINT"));

        // Admin responds to complaint in unified Feedback table
        mockMvc.perform(put("/api/admin/complaints/" + complaintId + "/respond")
                        .param("adminId", adminUser.getUserId().toString())
                        .param("response", "Da tiep nhan va ve sinh xe ngay lap tuc")
                        .param("status", "RESOLVED")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.adminResponse").value("Da tiep nhan va ve sinh xe ngay lap tuc"));
    }
}
