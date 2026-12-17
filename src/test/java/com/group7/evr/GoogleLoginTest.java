package com.group7.evr;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.entity.User;
import com.group7.evr.enums.UserRole;
import com.group7.evr.enums.UserStatus;
import com.group7.evr.repository.AuditLogRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.GoogleTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.auth.google.client-id=test-client-id.apps.googleusercontent.com",
        "app.auth.google.allow-dev-mock=true"
})
class GoogleLoginTest {

    private static final String CLIENT_ID = "test-client-id.apps.googleusercontent.com";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @MockitoBean private GoogleTokenVerifier googleTokenVerifier;
    @MockitoBean private EmailService emailService;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void googleConfig_exposesClientIdAndDisablesDevMockWhenConfigured() throws Exception {
        mockMvc.perform(get("/api/users/google-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.clientId").value(CLIENT_ID))
                .andExpect(jsonPath("$.devMockEnabled").value(false));
    }

    @Test
    void googleLogin_provisionsNewCustomerAndReusesExistingAccount() throws Exception {
        when(googleTokenVerifier.verifyIdToken("valid-google-jwt", CLIENT_ID))
                .thenReturn(new GoogleTokenVerifier.GoogleProfile(
                        "new.google@gmail.com",
                        "Nguyen Google",
                        "https://example.com/avatar.png",
                        true
                ));

        // 1. First login creates ACTIVE verified CUSTOMER + JWT
        mockMvc.perform(post("/api/users/google-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("credential", "valid-google-jwt"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.isNewUser").value(true))
                .andExpect(jsonPath("$.user.email").value("new.google@gmail.com"))
                .andExpect(jsonPath("$.user.name").value("Nguyen Google"))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.emailVerified").value(true));

        // 2. Second login reuses existing account without creating duplicate
        mockMvc.perform(post("/api/users/google-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("credential", "valid-google-jwt"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isNewUser").value(false))
                .andExpect(jsonPath("$.user.email").value("new.google@gmail.com"));
    }

    @Test
    void googleLogin_autoActivatesPendingUserAndBlocksSuspendedUser() throws Exception {
        User pending = new User();
        pending.setName("Pending User");
        pending.setEmail("pending@gmail.com");
        pending.setPasswordHash(passwordEncoder.encode("secret123"));
        pending.setRole(UserRole.STAFF);
        pending.setStatus(UserStatus.PENDING_VERIFICATION);
        pending.setEmailVerified(Boolean.FALSE);
        pending.setVerificationToken("123456");
        userRepository.save(pending);

        when(googleTokenVerifier.verifyIdToken("pending-jwt", CLIENT_ID))
                .thenReturn(new GoogleTokenVerifier.GoogleProfile("pending@gmail.com", "Pending User", "", true));

        mockMvc.perform(post("/api/users/google-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("credential", "pending-jwt"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("STAFF"))
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.emailVerified").value(true));

        User suspended = new User();
        suspended.setName("Blocked User");
        suspended.setEmail("blocked@gmail.com");
        suspended.setPasswordHash(passwordEncoder.encode("secret123"));
        suspended.setRole(UserRole.CUSTOMER);
        suspended.setStatus(UserStatus.SUSPENDED);
        suspended.setEmailVerified(Boolean.TRUE);
        userRepository.save(suspended);

        when(googleTokenVerifier.verifyIdToken("blocked-jwt", CLIENT_ID))
                .thenReturn(new GoogleTokenVerifier.GoogleProfile("blocked@gmail.com", "Blocked User", "", true));

        mockMvc.perform(post("/api/users/google-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("credential", "blocked-jwt"))))
                .andExpect(status().is4xxClientError());
    }
}
