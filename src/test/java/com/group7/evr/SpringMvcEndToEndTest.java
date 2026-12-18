package com.group7.evr;

import com.group7.evr.config.SessionAuthInterceptor;
import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import com.group7.evr.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SpringMvcEndToEndTest {

    private static final DateTimeFormatter ISO_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    @Autowired private MockMvc mockMvc;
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
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private CustomerRiskFlagRepository customerRiskFlagRepository;
    @Autowired private StaffScheduleRepository staffScheduleRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private VehicleDamageRepository vehicleDamageRepository;
    @Autowired private VehicleCleaningLogRepository vehicleCleaningLogRepository;
    @Autowired private ChargingAuditLogRepository chargingAuditLogRepository;
    @Autowired private ChargingViolationLogRepository chargingViolationLogRepository;
    @Autowired private ChargingPolicyConfigRepository chargingPolicyConfigRepository;

    @MockitoBean private EmailService emailService;

    private Station station1;
    private Station station2;
    private Vehicle vehicle1;
    private ChargingPort port1;
    private User adminUser;
    private User staffUser;
    private User customerUser;
    private MockHttpSession adminSession;
    private MockHttpSession staffSession;
    private MockHttpSession customerSession;

    @BeforeEach
    void setUp() throws Exception {
        chargingAuditLogRepository.deleteAll();
        chargingViolationLogRepository.deleteAll();
        vehicleCleaningLogRepository.deleteAll();
        vehicleDamageRepository.deleteAll();
        paymentRepository.deleteAll();
        feedbackRepository.deleteAll();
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
        chargingPolicyConfigRepository.deleteAll();

        station1 = new Station();
        station1.setName("Chi Nhanh Hai Chau");
        station1.setAddress("123 Bach Dang");
        station1.setOperatingHours("24/7");
        station1.setLatitude(16.0678);
        station1.setLongitude(108.2208);
        station1.setTotalSlots(1);
        station1.setAvailableSlots(1);
        station1 = stationRepository.save(station1);

        station2 = new Station();
        station2.setName("Chi Nhanh Son Tra");
        station2.setAddress("789 Ngo Quyen");
        station2.setOperatingHours("24/7");
        station2.setLatitude(16.0793);
        station2.setLongitude(108.2305);
        station2.setTotalSlots(0);
        station2.setAvailableSlots(0);
        station2 = stationRepository.save(station2);

        Model model = new Model();
        model.setBrand("VinFast");
        model.setModelName("VF 8 Plus");
        model.setVehicleType("SUV");
        model.setBasePrice(new BigDecimal("950000"));
        model = modelRepository.save(model);

        vehicle1 = new Vehicle();
        vehicle1.setModel(model);
        vehicle1.setStation(station1);
        vehicle1.setPlateNumber("43A-888.88");
        vehicle1.setBatteryLevel(new BigDecimal("95"));
        vehicle1.setMileage(new BigDecimal("1200"));
        vehicle1.setStatus(VehicleStatus.AVAILABLE);
        vehicle1 = vehicleRepository.save(vehicle1);

        port1 = new ChargingPort();
        port1.setStation(station1);
        port1.setPortCode("HC-DC01");
        port1.setChargerType(ChargerType.DC_FAST);
        port1.setConnectorType(ConnectorType.CCS2);
        port1.setMaxPowerKw(new BigDecimal("60"));
        port1.setHourlyRate(new BigDecimal("30000"));
        port1.setPricePerKwh(new BigDecimal("3858"));
        port1.setIdleFeePerMinute(new BigDecimal("2000"));
        port1.setStatus(ChargingPortStatus.AVAILABLE);
        port1 = chargingPortRepository.save(port1);

        adminUser = createUser("admin@evr.test", "Admin EVR", UserRole.ADMIN, null);
        staffUser = createUser("staff@evr.test", "Staff EVR", UserRole.STAFF, station1);
        customerUser = createUser("customer@evr.test", "Customer EVR", UserRole.CUSTOMER, null);

        adminSession = loginAs("admin@evr.test", "secret123", "/admin/dashboard");
        staffSession = loginAs("staff@evr.test", "secret123", "/staff/dashboard");
        customerSession = loginAs("customer@evr.test", "secret123", "/dashboard");
    }

    private User createUser(String email, String name, UserRole role, Station station) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPhone("0901234567");
        u.setPasswordHash(passwordEncoder.encode("secret123"));
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setEmailVerified(Boolean.TRUE);
        u.setStation(station);
        return userRepository.save(u);
    }

    private MockHttpSession loginAs(String email, String password, String expectedRedirect) throws Exception {
        MvcResult res = mockMvc.perform(post("/login")
                        .param("email", email)
                        .param("password", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(expectedRedirect))
                .andReturn();
        MockHttpSession session = (MockHttpSession) res.getRequest().getSession(false);
        assertNotNull(session);
        assertNotNull(session.getAttribute(SessionAuthInterceptor.SESSION_USER_KEY));
        return session;
    }

    @Test
    void publicPages_and_sessionRbac_workEndToEnd() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(view().name("public/landing"));
        mockMvc.perform(get("/stations")).andExpect(status().isOk()).andExpect(view().name("public/stations"));
        mockMvc.perform(get("/stations/" + station1.getStationId() + "/ports"))
                .andExpect(status().isOk()).andExpect(view().name("public/station-ports"));
        mockMvc.perform(get("/vehicles")).andExpect(status().isOk()).andExpect(view().name("public/vehicles"));
        mockMvc.perform(get("/vehicles/" + vehicle1.getVehicleId()))
                .andExpect(status().isOk()).andExpect(view().name("public/vehicle-detail"));

        // Unauthenticated protected route redirects to /login
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // Customer blocked from /admin/** and /staff/**
        mockMvc.perform(get("/admin/dashboard").session(customerSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/staff/dashboard").session(customerSession))
                .andExpect(status().isForbidden());

        // Staff allowed /staff/**, blocked from /admin/**
        mockMvc.perform(get("/staff/dashboard").session(staffSession))
                .andExpect(status().isOk())
                .andExpect(view().name("staff/dashboard"));
        mockMvc.perform(get("/admin/dashboard").session(staffSession))
                .andExpect(status().isForbidden());

        // Register + auto-activate / login flow
        mockMvc.perform(get("/register")).andExpect(status().isOk()).andExpect(view().name("auth/register"));
        mockMvc.perform(post("/register")
                        .param("name", "New Member")
                        .param("email", "newmember@evr.test")
                        .param("phone", "0912345678")
                        .param("password", "secret123")
                        .param("address", "Da Nang"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void customer_staff_and_admin_mvcViews_and_flows_succeed() throws Exception {
        // Customer creates contract via MVC POST
        LocalDateTime start = LocalDateTime.now().plusHours(2).withSecond(0).withNano(0);
        LocalDateTime end = start.plusDays(1);
        MvcResult createRes = mockMvc.perform(post("/contracts/create")
                        .session(customerSession)
                        .param("stationId", station1.getStationId().toString())
                        .param("vehicleId", vehicle1.getVehicleId().toString())
                        .param("startTime", start.format(ISO_MINUTE))
                        .param("endTime", end.format(ISO_MINUTE))
                        .param("depositMethod", "VIETQR"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String redirected = createRes.getResponse().getRedirectedUrl();
        assertNotNull(redirected);
        assertTrue(redirected.startsWith("/contracts/"));
        int contractId = Integer.parseInt(redirected.substring("/contracts/".length()));

        // Customer views contract detail, profile, analytics, feedback
        mockMvc.perform(get("/contracts/" + contractId).session(customerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hợp đồng Thuê xe")));
        mockMvc.perform(get("/profile").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/profile/edit").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/profile/password").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/analytics").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/feedback").session(customerSession)).andExpect(status().isOk());

        // Staff signs contract at counter & processes return
        mockMvc.perform(get("/staff/contracts").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/staff/contracts/" + contractId).session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(post("/staff/contracts/" + contractId + "/sign")
                        .session(staffSession)
                        .param("renterSignature", "Renter Signed")
                        .param("staffSignature", "Staff Signed"))
                .andExpect(status().is3xxRedirection());

        assertEquals(ContractStatus.ACTIVE, contractRepository.findById(contractId).orElseThrow().getStatus());

        mockMvc.perform(post("/staff/contracts/" + contractId + "/return")
                        .session(staffSession)
                        .param("batteryLevel", "75")
                        .param("cleanlinessStatus", "CLEAN")
                        .param("damageDescription", "OK"))
                .andExpect(status().is3xxRedirection());

        assertEquals(ContractStatus.COMPLETED, contractRepository.findById(contractId).orElseThrow().getStatus());

        // Customer charging pages & Staff charging/lifecycle/maintenance pages render cleanly
        mockMvc.perform(get("/charging").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/charging/create").session(customerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/staff/charging").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/staff/lifecycle").session(staffSession)).andExpect(status().isOk());
        mockMvc.perform(get("/staff/maintenance").session(staffSession)).andExpect(status().isOk());

        // All Admin MVC pages render with HTTP 200
        for (String adminUrl : new String[]{
                "/admin/dashboard", "/admin/users", "/admin/customers", "/admin/stations",
                "/admin/vehicles", "/admin/fleet/dispatch", "/admin/charging-ports",
                "/admin/charging-policy", "/admin/contracts", "/admin/staff",
                "/admin/complaints", "/admin/payments", "/admin/reports"
        }) {
            mockMvc.perform(get(adminUrl).session(adminSession))
                    .andExpect(status().isOk());
        }
    }
}
