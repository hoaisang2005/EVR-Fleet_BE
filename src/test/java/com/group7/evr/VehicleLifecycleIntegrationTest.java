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
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end integration tests verifying all 10 required real-world Vehicle Lifecycle scenarios
 * (Condition, Handover, Return Inspection, Mandatory Cleaning, Old vs New Damages, External Garage Repair,
 * Independent Maintenance Schedules, Full History/Search, and 3-Role RBAC Isolation).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VehicleLifecycleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private StationRepository stationRepository;
    @Autowired private ModelRepository modelRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ContractRepository contractRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private VehicleConditionReportRepository reportRepository;
    @Autowired private VehicleDamageRepository damageRepository;
    @Autowired private VehicleCleaningLogRepository cleaningLogRepository;
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @MockitoBean private EmailService emailService;

    private Station station;
    private Vehicle vehicle;
    private User staff;
    private User customer1;
    private User customer2;
    private String staffToken;
    private String customer1Token;
    private String customer2Token;

    @BeforeEach
    void setUp() throws Exception {
        paymentRepository.deleteAll();
        damageRepository.deleteAll();
        cleaningLogRepository.deleteAll();
        reportRepository.deleteAll();
        maintenanceRepository.deleteAll();
        contractRepository.deleteAll();
        auditLogRepository.deleteAll();
        vehicleRepository.deleteAll();
        userRepository.deleteAll();
        modelRepository.deleteAll();
        stationRepository.deleteAll();

        station = new Station();
        station.setName("Chi Nhanh Hai Chau");
        station.setAddress("123 Bach Dang, Da Nang");
        station.setOperatingHours("24/7");
        station.setTotalSlots(2);
        station.setAvailableSlots(2);
        station = stationRepository.save(station);

        Model model = new Model();
        model.setBrand("VinFast");
        model.setModelName("VF 5 Plus");
        model.setVehicleType("Compact SUV");
        model.setBasePrice(new BigDecimal("450000"));
        model.setFeatures("ADAS;Sac nhanh");
        model = modelRepository.save(model);

        vehicle = new Vehicle();
        vehicle.setModel(model);
        vehicle.setStation(station);
        vehicle.setPlateNumber("43A-555.99");
        vehicle.setBatteryLevel(new BigDecimal("90"));
        vehicle.setMileage(new BigDecimal("2000"));
        vehicle.setStatus(VehicleStatus.AVAILABLE);
        vehicle.setDamageStatus(VehicleDamageStatus.NO_DAMAGE);
        vehicle = vehicleRepository.save(vehicle);

        staff = saveUser("staff.lc@evr.test", "Tran Staff", "0901000001", UserRole.STAFF, station);
        customer1 = saveUser("cus1.lc@evr.test", "Nguyen Khach Mot", "0902000001", UserRole.CUSTOMER, null);
        customer2 = saveUser("cus2.lc@evr.test", "Le Khach Hai", "0902000002", UserRole.CUSTOMER, null);

        staffToken = loginToken("staff.lc@evr.test");
        customer1Token = loginToken("cus1.lc@evr.test");
        customer2Token = loginToken("cus2.lc@evr.test");
    }

    private User saveUser(String email, String name, String phone, UserRole role, Station st) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPhone(phone);
        u.setPasswordHash(passwordEncoder.encode("secret123"));
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setEmailVerified(Boolean.TRUE);
        u.setStation(st);
        return userRepository.save(u);
    }

    private String loginToken(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "secret123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private Contract createActiveContract(User customer, int startOffsetHours) {
        Contract c = new Contract();
        c.setUser(customer);
        c.setVehicle(vehicle);
        c.setStation(station);
        c.setStaff(staff);
        c.setStartTime(LocalDateTime.now().plusHours(startOffsetHours));
        c.setEndTime(LocalDateTime.now().plusHours(startOffsetHours + 24));
        c.setTotalPrice(new BigDecimal("450000"));
        c.setStatus(ContractStatus.ACTIVE);
        c.setSignedAt(LocalDateTime.now());
        vehicle.setStatus(VehicleStatus.RENTED);
        vehicleRepository.save(vehicle);
        return contractRepository.save(c);
    }

    @Test
    void scenarios1And4_cleanReturnWithoutNewDamage_requiresCleaningAndDoesNotAutoCreateMaintenance() throws Exception {
        Contract contract = createActiveContract(customer1, -24);

        // Staff performs mandatory return inspection (no new damage) -> vehicle enters CLEANING (not AVAILABLE yet)
        mockMvc.perform(post("/api/staff/lifecycle/contracts/" + contract.getContractId() + "/return-inspection")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "battery", 15, // even with low battery, must NOT auto-create maintenance!
                                "mileage", 2150,
                                "exteriorNotes", "Nguyen ven",
                                "interiorNotes", "Sach se",
                                "damageDescription", "Khong phat sinh loi moi"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicle.status").value("CLEANING"))
                .andExpect(jsonPath("$.newDamages", hasSize(0)));

        // Rule #3 & Scenario 4: NO maintenance auto-created on return
        assertEquals(0, maintenanceRepository.findByVehicleVehicleId(vehicle.getVehicleId()).size());

        // Staff completes mandatory cleaning -> vehicle becomes AVAILABLE again
        mockMvc.perform(post("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/cleaning")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractId", contract.getContractId(),
                                "cleanedExterior", true,
                                "cleanedInterior", true,
                                "vacuumed", true,
                                "wipedSeatsAndDashboard", true,
                                "cleanedTrunk", true,
                                "checkedAccessories", true,
                                "notes", "Da ve sinh du 6 hang muc"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationalStatus").value("AVAILABLE"));

        assertEquals(0, maintenanceRepository.findByVehicleVehicleId(vehicle.getVehicleId()).size());
    }

    @Test
    void scenarios2_3_6_8_9_10_damageLifecycleAcrossMultipleRentalsRepairAndSearch() throws Exception {
        // Scenario 2: Customer 1 returns vehicle with a minor new scratch (pending verification -> no auto-blame!)
        Contract contract1 = createActiveContract(customer1, -48);
        MvcResult returnRes = mockMvc.perform(post("/api/staff/lifecycle/contracts/" + contract1.getContractId() + "/return-inspection")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "battery", 78,
                                "mileage", 2200,
                                "evidenceStatus", "PENDING_VERIFICATION",
                                "photos", List.of("/uploads/lifecycle/before1.jpg"),
                                "videos", List.of("/uploads/lifecycle/before1.mp4"),
                                "newDamages", List.of(Map.of(
                                        "location", "Can truoc ben phai",
                                        "description", "Xuoc son nhe 3cm",
                                        "severity", "LOW",
                                        "affectsSafety", false,
                                        "pendingVerification", true,
                                        "beforePhotos", List.of("/uploads/lifecycle/before1.jpg"),
                                        "beforeVideos", List.of("/uploads/lifecycle/before1.mp4")
                                ))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newDamages", hasSize(1)))
                .andExpect(jsonPath("$.newDamages[0].status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.newDamages[0].customerResponsible").value(nullValue()))
                .andReturn();

        JsonNode createdDmg = objectMapper.readTree(returnRes.getResponse().getContentAsString()).get("newDamages").get(0);
        int damageId = createdDmg.get("damageId").asInt();
        String damageCode = createdDmg.get("damageCode").asText();
        assertTrue(damageCode.startsWith("DMG-"));

        // Complete mandatory cleaning -> minor cosmetic damage does NOT block AVAILABLE! (Scenario 3 & 6)
        mockMvc.perform(post("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/cleaning")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("notes", "Ve sinh xong"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationalStatus").value("AVAILABLE"));

        // Scenario 6: Staff plans repair for later (PENDING_ACTION) — vehicle remains rentable & active damage visible to public!
        mockMvc.perform(put("/api/staff/lifecycle/damages/" + damageId + "/plan")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "PENDING_ACTION",
                                "repairPlan", "Dam son vao dot bao duong thang sau",
                                "estimatedRepairCost", 450000
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_ACTION"));

        // Public condition shows active damage to next customer (Customer 2) and canRent == true
        mockMvc.perform(get("/api/vehicles/" + vehicle.getVehicleId() + "/condition"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canRent").value(true))
                .andExpect(jsonPath("$.activeDamages", hasSize(1)))
                .andExpect(jsonPath("$.activeDamages[0].damageCode").value(damageCode));

        // Scenario 3: Customer 2 rents & returns cleanly -> pre-existing damage is NOT duplicated!
        Contract contract2 = createActiveContract(customer2, -20);
        mockMvc.perform(post("/api/staff/lifecycle/contracts/" + contract2.getContractId() + "/handover")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("battery", 78, "mileage", 2200))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.existingDamageSnapshot", containsString(damageCode)));

        mockMvc.perform(post("/api/staff/lifecycle/contracts/" + contract2.getContractId() + "/return-inspection")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("battery", 65, "mileage", 2320))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preExistingDamages", hasSize(1)))
                .andExpect(jsonPath("$.newDamages", hasSize(0)));

        // Still strictly 1 damage record total (no duplicate!)
        assertEquals(1, damageRepository.findByVehicleVehicleIdOrderByDetectedAtDesc(vehicle.getVehicleId()).size());

        // Scenario 8 & 9: Staff sends to external garage -> completes repair -> hidden from active list, preserved in history!
        mockMvc.perform(put("/api/staff/lifecycle/damages/" + damageId + "/repair-start")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "repairVendor", "Gara VinFast Da Nang",
                                "lockVehicleForRepair", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REPAIR"));

        // Finish cleaning first so completing repair unlocks to AVAILABLE
        mockMvc.perform(post("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/cleaning")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("notes", "Ve sinh xong"))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/staff/lifecycle/damages/" + damageId + "/repair-complete")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "repairSummary", "Da son dam va danh bong hoan hao",
                                "actualRepairCost", 420000,
                                "afterPhotos", List.of("/uploads/lifecycle/after1.jpg"),
                                "afterVideos", List.of("/uploads/lifecycle/after1.mp4")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        // Public condition now hides resolved damage (activeDamages == 0)
        mockMvc.perform(get("/api/vehicles/" + vehicle.getVehicleId() + "/condition"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeDamages", hasSize(0)))
                .andExpect(jsonPath("$.canRent").value(true));

        // Full vehicle history STILL retains resolved damage with before + after media & actual cost
        mockMvc.perform(get("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/history")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.damages", hasSize(1)))
                .andExpect(jsonPath("$.damages[0].status").value("RESOLVED"))
                .andExpect(jsonPath("$.damages[0].beforePhotos[0]").value("/uploads/lifecycle/before1.jpg"))
                .andExpect(jsonPath("$.damages[0].afterPhotos[0]").value("/uploads/lifecycle/after1.jpg"))
                .andExpect(jsonPath("$.totalRepairCost").value(420000));

        // Scenario 10: Search by customer phone & contractId finds the exact damage record & customer history
        mockMvc.perform(get("/api/staff/lifecycle/search")
                        .param("phone", "0902000001")
                        .param("contractId", contract1.getContractId().toString())
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.damages", hasSize(1)))
                .andExpect(jsonPath("$.damages[0].damageCode").value(damageCode));

        // RBAC isolation: Customer cannot access Staff lifecycle routes (403) nor another customer's contract lifecycle (403)
        mockMvc.perform(get("/api/staff/lifecycle/vehicles")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/contracts/" + contract1.getContractId() + "/lifecycle")
                        .header("Authorization", "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.damages", hasSize(1)));

        mockMvc.perform(get("/api/contracts/" + contract1.getContractId() + "/lifecycle")
                        .header("Authorization", "Bearer " + customer2Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void scenarios5And7_independent6MonthMaintenanceScheduleAndSafetyBlockingDamage() throws Exception {
        // Scenario 5: Vehicle due for 6-month maintenance -> flagged OVERDUE until Staff actually confirms completion
        vehicle.setLastMaintenanceDate(Date.valueOf(LocalDate.now().minusMonths(7)));
        vehicleRepository.save(vehicle);

        mockMvc.perform(put("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/maintenance-schedule")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "maintenanceCycleType", "EVERY_6_MONTHS"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/staff/lifecycle/maintenance/overview")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overdueCount").value(1))
                .andExpect(jsonPath("$.schedules[0].dueStatus").value("OVERDUE"));

        // Create & complete real maintenance record -> advances schedule & becomes OK
        MvcResult maintRes = mockMvc.perform(post("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/maintenance")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "maintenanceType", "Bao duong 6 thang",
                                "issueDescription", "Kiem tra phanh, lop, pin cao ap",
                                "vendorName", "Xuong VinFast Da Nang",
                                "status", "IN_PROGRESS"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        int maintenanceId = objectMapper.readTree(maintRes.getResponse().getContentAsString()).get("maintenanceId").asInt();

        mockMvc.perform(put("/api/staff/lifecycle/maintenance/" + maintenanceId + "/complete")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "cost", 1200000,
                                "mileageAtMaintenance", 2500,
                                "remarks", "Dat chuan an toan"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        mockMvc.perform(get("/api/staff/lifecycle/maintenance/overview")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overdueCount").value(0))
                .andExpect(jsonPath("$.schedules[0].dueStatus").value("OK"));

        // Scenario 7: Severe safety-affecting damage automatically blocks vehicle from new bookings!
        mockMvc.perform(post("/api/staff/lifecycle/vehicles/" + vehicle.getVehicleId() + "/damages")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "location", "He thong phanh truoc",
                                "description", "Ro ri dau phanh, mat an toan van hanh",
                                "severity", "CRITICAL",
                                "affectsSafety", true,
                                "originType", "PRE_EXISTING"
                        ))))
                .andExpect(status().isOk());

        Vehicle updated = vehicleRepository.findById(vehicle.getVehicleId()).orElseThrow();
        assertEquals(VehicleStatus.TEMPORARILY_UNAVAILABLE, updated.getStatus());

        // Public condition confirms canRent == false
        mockMvc.perform(get("/api/vehicles/" + vehicle.getVehicleId() + "/condition"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canRent").value(false));

        // Attempt to book unsafe vehicle is rejected!
        LocalDateTime start = LocalDateTime.now().plusHours(3).withSecond(0).withNano(0);
        mockMvc.perform(post("/api/contracts")
                        .param("userId", customer1.getUserId().toString())
                        .header("Authorization", "Bearer " + customer1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "vehicle", Map.of("vehicleId", vehicle.getVehicleId()),
                                "station", Map.of("stationId", station.getStationId()),
                                "startTime", start.toString(),
                                "endTime", start.plusDays(1).toString()
                        ))))
                .andExpect(status().isConflict());
    }
}
