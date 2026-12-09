package com.group7.evr.controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.config.JwtTokenService;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;
import com.group7.evr.enums.UserRole;
import com.group7.evr.enums.UserStatus;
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

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserAuthControllerTest {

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
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private CustomerRiskFlagRepository customerRiskFlagRepository;
    @Autowired private StaffScheduleRepository staffScheduleRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @MockitoBean private EmailService emailService;

    private User adminUser;
    private User staffUser;
    private User customerA;
    private User customerB;
    private String adminToken;
    private String staffToken;
    private String customerAToken;

    @BeforeEach
    void setUp() throws Exception {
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

        Station station = new Station();
        station.setName("Chi Nhanh Hai Chau");
        station.setAddress("123 Bach Dang");
        station = stationRepository.save(station);

        adminUser = createUser("admin@part1.test", "Admin", UserRole.ADMIN, null);
        staffUser = createUser("staff@part1.test", "Staff", UserRole.STAFF, station);
        customerA = createUser("customera@part1.test", "Customer A", UserRole.CUSTOMER, null);
        customerB = createUser("customerb@part1.test", "Customer B", UserRole.CUSTOMER, null);

        adminToken = login("admin@part1.test", "secret123");
        staffToken = login("staff@part1.test", "secret123");
        customerAToken = login("customera@part1.test", "secret123");
    }

    private User createUser(String email, String name, UserRole role, Station station) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPhone("0901234567");
        u.setAddress("Da Nang");
        u.setPasswordHash(passwordEncoder.encode("secret123"));
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setEmailVerified(Boolean.TRUE);
        u.setStation(station);
        return userRepository.save(u);
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void registerValidation_verifyEmail_resend_andLoginNeverLeakSensitiveFields() throws Exception {
        // Invalid DTO returns 400 with field errors
        mockMvc.perform(post("/api/users/register")
                        .param("name", "A")
                        .param("email", "not-an-email")
                        .param("phone", "")
                        .param("password", "123")
                        .param("address", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.errors").isMap());

        // Valid registration returns sanitized User without passwordHash or verificationToken
        MvcResult regRes = mockMvc.perform(post("/api/users/register")
                        .param("name", "Nguyen Van Moi")
                        .param("email", "NewUser@EVR.test")
                        .param("phone", "0912345678")
                        .param("password", "secret123")
                        .param("address", "123 Le Loi")
                        .param("dateOfBirth", "1995-05-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("newuser@evr.test"))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andReturn();

        String regJson = regRes.getResponse().getContentAsString();
        assertFalse(regJson.contains("passwordHash"));
        assertFalse(regJson.contains("verificationToken"));

        // Unverified user cannot login yet
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "newuser@evr.test",
                                "password", "secret123"))))
                .andExpect(status().isBadRequest());

        // Resend verification works
        mockMvc.perform(post("/api/users/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "newuser@evr.test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").isNotEmpty());

        String token = userRepository.findByEmailIgnoreCase("newuser@evr.test").getVerificationToken();
        assertNotNull(token);

        // Verify email redirects to frontend /login?verified=true
        mockMvc.perform(get("/api/users/verify-email").param("token", token))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", containsString("verified=true")));

        // Verified user can login and /api/users/me works without leaking passwordHash
        String newToken = login("newuser@evr.test", "secret123");
        MvcResult meRes = mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("newuser@evr.test"))
                .andReturn();

        assertFalse(meRes.getResponse().getContentAsString().contains("passwordHash"));
    }

    @Test
    void idorProtection_blocksCustomerFromAccessingOrModifyingOtherUsers() throws Exception {
        // Customer A cannot read Customer B
        mockMvc.perform(get("/api/users/" + customerB.getUserId())
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        // Customer A cannot update Customer B
        mockMvc.perform(put("/api/users/" + customerB.getUserId())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Hacked"))))
                .andExpect(status().isForbidden());

        // Customer A cannot change Admin's password
        mockMvc.perform(put("/api/users/" + adminUser.getUserId() + "/password")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "secret123",
                                "newPassword", "hacked123"))))
                .andExpect(status().isForbidden());

        // Customer A CAN read & update own profile
        mockMvc.perform(get("/api/users/" + customerA.getUserId())
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("customera@part1.test"));

        mockMvc.perform(put("/api/users/" + customerA.getUserId())
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Customer A Updated"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Customer A Updated"));
    }

    @Test
    void rbacProtection_enforcesAdminAndStaffPermissions() throws Exception {
        // Customer cannot list users, risk users, update status, verify user, or manage staff
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/risk").header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/users/" + customerB.getUserId() + "/status")
                        .param("status", "SUSPENDED")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/users/" + customerB.getUserId() + "/verify")
                        .header("Authorization", "Bearer " + customerAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/staff")
                        .header("Authorization", "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "X", "email", "x@evr.test"))))
                .andExpect(status().isForbidden());

        // Staff cannot create staff (403), but CAN verify user (200)
        mockMvc.perform(post("/api/staff")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "X", "email", "x@evr.test"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/users/" + customerB.getUserId() + "/verify")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Admin CAN list users and update status
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount", greaterThanOrEqualTo(4)));

        mockMvc.perform(put("/api/users/" + customerB.getUserId() + "/status")
                        .param("status", "SUSPENDED")
                        .param("reason", "Policy violation")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
    }

    @Test
    void jwtTokenService_rejectsTokenMissingExpiration() {
        JwtTokenService service = new JwtTokenService("test-secret-key-for-evr-unit-tests-32bytes", 3600000L);
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payloadNoExp = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"1\",\"role\":\"ADMIN\"}".getBytes(StandardCharsets.UTF_8));
        String fakeToken = header + "." + payloadNoExp + ".invalidSig";

        assertThrows(IllegalArgumentException.class, () -> service.parseAndValidate(fakeToken));

        // Verify JSON node helper still works
        JsonNode node = objectMapper.valueToTree(Map.of("ok", true));
        assertTrue(node.get("ok").asBoolean());
    }
}
