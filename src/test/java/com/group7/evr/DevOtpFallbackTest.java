package com.group7.evr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group7.evr.repository.AuditLogRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.mail.username=",
        "spring.mail.password=",
        "app.auth.expose-dev-otp=true"
})
class DevOtpFallbackTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @MockitoBean private EmailService emailService;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void devModeWithoutSmtp_exposesOtpOnRegisterAndResendAndVerifiesAccount() throws Exception {
        String email = "dev.otp.user@evr.test";

        MvcResult registerRes = mockMvc.perform(multipart("/api/users/register")
                        .param("name", "Dev OTP User")
                        .param("email", email)
                        .param("phone", "0909123456")
                        .param("password", "secret123")
                        .param("address", "Da Nang")
                        .param("dateOfBirth", "2000-01-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.devOtp").isString())
                .andReturn();

        JsonNode registerJson = objectMapper.readTree(registerRes.getResponse().getContentAsString());
        String initialOtp = registerJson.get("devOtp").asText();
        assertTrue(initialOtp.matches("\\d{6}"), "Initial devOtp must be 6 digits");
        verify(emailService, never()).sendRegistrationConfirmation(any(), any());

        MvcResult resendRes = mockMvc.perform(post("/api/users/resend-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.devOtp").isString())
                .andReturn();

        String resentOtp = objectMapper.readTree(resendRes.getResponse().getContentAsString()).get("devOtp").asText();
        assertTrue(resentOtp.matches("\\d{6}"), "Resent devOtp must be 6 digits");
        verify(emailService, never()).sendRegistrationConfirmation(any(), any());

        mockMvc.perform(post("/api/users/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "otp", resentOtp))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.emailVerified").value(true));
    }
}
