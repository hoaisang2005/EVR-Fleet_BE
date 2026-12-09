package com.group7.evr.service;

import com.group7.evr.config.JwtTokenService;
import com.group7.evr.dto.UserRegistrationRequest;
import com.group7.evr.entity.CustomerRiskFlag;
import com.group7.evr.entity.User;
import com.group7.evr.enums.UserRole;
import com.group7.evr.enums.UserStatus;
import com.group7.evr.repository.AuditLogRepository;
import com.group7.evr.repository.CustomerRiskFlagRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.service.impl.UserServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAuthServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private CustomerRiskFlagRepository customerRiskFlagRepository;
    @Mock private EmailService emailService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtTokenService jwtTokenService;

    @InjectMocks private UserServiceImpl userService;

    @Test
    void register_normalizesEmail_savesValidUser_andSendsVerificationEmail() throws Exception {
        UserRegistrationRequest req = new UserRegistrationRequest();
        req.setName("  Nguyen Van A  ");
        req.setEmail("  User.Test@Example.COM ");
        req.setPhone("0901234567");
        req.setPassword("secret123");
        req.setAddress("Da Nang");
        req.setDateOfBirth(LocalDate.of(1998, 5, 20));

        when(userRepository.findByEmailIgnoreCase("user.test@example.com")).thenReturn(null);
        when(userRepository.findByEmail("user.test@example.com")).thenReturn(null);
        when(passwordEncoder.encode("secret123")).thenReturn("hashed-pw");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setUserId(10);
            return u;
        });

        User saved = userService.register(req, null, null);

        assertEquals(10, saved.getUserId());
        assertEquals("user.test@example.com", saved.getEmail());
        assertEquals("Nguyen Van A", saved.getName());
        assertEquals(UserRole.CUSTOMER, saved.getRole());
        assertEquals(UserStatus.PENDING_VERIFICATION, saved.getStatus());
        assertNull(saved.getPasswordHash());
        verify(emailService).sendRegistrationConfirmation(any(User.class), contains("token="));
    }

    @Test
    void register_rejectsCaseInsensitiveDuplicateEmail() {
        UserRegistrationRequest req = new UserRegistrationRequest();
        req.setName("Test User");
        req.setEmail("Duplicate@EVR.com");
        req.setPhone("0901234567");
        req.setPassword("secret123");
        req.setAddress("HCM");

        User existing = new User();
        existing.setUserId(1);
        existing.setEmail("duplicate@evr.com");
        when(userRepository.findByEmailIgnoreCase("duplicate@evr.com")).thenReturn(existing);

        assertThrows(IllegalStateException.class, () -> userService.register(req, null, null));
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_rejectsInvalidImageFileType() {
        UserRegistrationRequest req = new UserRegistrationRequest();
        req.setName("Test User");
        req.setEmail("new@evr.com");
        req.setPhone("0901234567");
        req.setPassword("secret123");
        req.setAddress("HCM");

        when(userRepository.findByEmailIgnoreCase("new@evr.com")).thenReturn(null);
        when(userRepository.findByEmail("new@evr.com")).thenReturn(null);
        when(passwordEncoder.encode("secret123")).thenReturn("hashed");

        MockMultipartFile badFile = new MockMultipartFile(
                "personalIdImage",
                "../../evil.exe",
                "application/octet-stream",
                "binary".getBytes()
        );

        assertThrows(IllegalArgumentException.class, () -> userService.register(req, badFile, null));
    }

    @Test
    void verifyEmailToken_activatesAccountAndClearsToken() {
        User pending = new User();
        pending.setUserId(5);
        pending.setEmail("pending@evr.com");
        pending.setStatus(UserStatus.PENDING_VERIFICATION);
        pending.setEmailVerified(false);
        pending.setVerificationToken("valid-token");
        pending.setVerificationTokenExpiry(LocalDateTime.now().plusHours(2));

        when(userRepository.findByVerificationToken("valid-token")).thenReturn(pending);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User verified = userService.verifyEmailToken("valid-token");

        assertTrue(Boolean.TRUE.equals(verified.getEmailVerified()));
        assertEquals(UserStatus.ACTIVE, verified.getStatus());
        assertNotNull(verified.getVerifiedAt());
        assertNull(pending.getVerificationToken());
    }

    @Test
    void verifyEmailToken_rejectsExpiredToken() {
        User pending = new User();
        pending.setUserId(5);
        pending.setVerificationToken("expired-token");
        pending.setVerificationTokenExpiry(LocalDateTime.now().minusMinutes(5));

        when(userRepository.findByVerificationToken("expired-token")).thenReturn(pending);

        assertThrows(RuntimeException.class, () -> userService.verifyEmailToken("expired-token"));
    }

    @Test
    void resendVerificationEmail_generatesNewTokenForPendingUser_andRejectsActiveUser() {
        User pending = new User();
        pending.setUserId(6);
        pending.setEmail("pending@evr.com");
        pending.setStatus(UserStatus.PENDING_VERIFICATION);
        pending.setEmailVerified(false);

        when(userRepository.findByEmailIgnoreCase("pending@evr.com")).thenReturn(pending);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        userService.resendVerificationEmail("PENDING@evr.com");

        assertNotNull(pending.getVerificationToken());
        verify(emailService).sendRegistrationConfirmation(eq(pending), contains("token="));

        User active = new User();
        active.setUserId(7);
        active.setEmail("active@evr.com");
        active.setStatus(UserStatus.ACTIVE);
        active.setEmailVerified(true);
        when(userRepository.findByEmailIgnoreCase("active@evr.com")).thenReturn(active);

        assertThrows(IllegalStateException.class, () -> userService.resendVerificationEmail("active@evr.com"));
    }

    @Test
    void verifyUser_setsBothActiveStatusAndEmailVerified() {
        User user = new User();
        user.setUserId(8);
        user.setStatus(UserStatus.PENDING_VERIFICATION);
        user.setEmailVerified(false);
        User admin = new User();
        admin.setUserId(1);

        when(userRepository.findById(8)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User result = userService.verifyUser(8, admin);

        assertEquals(UserStatus.ACTIVE, result.getStatus());
        assertTrue(Boolean.TRUE.equals(result.getEmailVerified()));
        assertNotNull(result.getVerifiedAt());
    }

    @Test
    void login_validatesVerifiedStatusAndGeneratesJwt() {
        User active = new User();
        active.setUserId(8);
        active.setEmail("cust@evr.com");
        active.setPasswordHash("encoded");
        active.setRole(UserRole.CUSTOMER);
        active.setStatus(UserStatus.ACTIVE);
        active.setEmailVerified(true);

        when(userRepository.findByEmailIgnoreCase("cust@evr.com")).thenReturn(active);
        when(passwordEncoder.matches("password123", "encoded")).thenReturn(true);
        when(jwtTokenService.generateToken(active)).thenReturn("jwt.token.value");

        Map<String, Object> res = userService.login("CUST@evr.com", "password123");

        assertEquals("jwt.token.value", res.get("token"));
        assertNotNull(res.get("user"));

        active.setEmailVerified(false);
        assertThrows(RuntimeException.class, () -> userService.login("cust@evr.com", "password123"));

        active.setEmailVerified(true);
        active.setStatus(UserStatus.SUSPENDED);
        assertThrows(RuntimeException.class, () -> userService.login("cust@evr.com", "password123"));
    }

    @Test
    void updateUser_ignoresStatusEscalation_andRejectsDuplicateEmail() {
        User existing = new User();
        existing.setUserId(8);
        existing.setEmail("old@evr.com");
        existing.setRole(UserRole.CUSTOMER);
        existing.setStatus(UserStatus.ACTIVE);

        User updates = new User();
        updates.setName("Updated Name");
        updates.setStatus(UserStatus.SUSPENDED); // Should be ignored
        updates.setEmail("taken@evr.com");

        when(userRepository.findById(8)).thenReturn(Optional.of(existing));
        when(userRepository.existsByEmailIgnoreCaseAndUserIdNot("taken@evr.com", 8)).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> userService.updateUser(8, updates));

        updates.setEmail("new@evr.com");
        when(userRepository.existsByEmailIgnoreCaseAndUserIdNot("new@evr.com", 8)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User updated = userService.updateUser(8, updates);
        assertEquals(UserStatus.ACTIVE, updated.getStatus());
        assertEquals("new@evr.com", updated.getEmail());
    }

    @Test
    void changePassword_rejectsWrongCurrentPassword_andRejectsSamePassword() {
        User user = new User();
        user.setUserId(8);
        user.setPasswordHash("encoded-old");

        when(userRepository.findById(8)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encoded-old")).thenReturn(false);
        assertThrows(RuntimeException.class, () -> userService.changePassword(8, "wrong", "newpass123"));

        when(passwordEncoder.matches("oldpass", "encoded-old")).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> userService.changePassword(8, "oldpass", "oldpass"));
    }

    @Test
    void getRiskUsers_returnsFlaggedAndSuspendedCustomersOnly() {
        User pendingCustomer = new User();
        pendingCustomer.setUserId(10);
        pendingCustomer.setRole(UserRole.CUSTOMER);
        pendingCustomer.setStatus(UserStatus.PENDING_VERIFICATION);

        User flaggedCustomer = new User();
        flaggedCustomer.setUserId(11);
        flaggedCustomer.setRole(UserRole.CUSTOMER);
        flaggedCustomer.setStatus(UserStatus.ACTIVE);

        User suspendedCustomer = new User();
        suspendedCustomer.setUserId(12);
        suspendedCustomer.setRole(UserRole.CUSTOMER);
        suspendedCustomer.setStatus(UserStatus.SUSPENDED);

        CustomerRiskFlag flag = new CustomerRiskFlag();
        flag.setCustomer(flaggedCustomer);
        flag.setRiskScore(8);
        flag.setReason("Late return");

        when(customerRiskFlagRepository.findAll()).thenReturn(List.of(flag));
        when(userRepository.findAll()).thenReturn(List.of(pendingCustomer, flaggedCustomer, suspendedCustomer));

        List<User> riskUsers = userService.getRiskUsers();

        assertEquals(2, riskUsers.size());
        assertTrue(riskUsers.stream().anyMatch(u -> u.getUserId().equals(11)));
        assertTrue(riskUsers.stream().anyMatch(u -> u.getUserId().equals(12)));
        assertFalse(riskUsers.stream().anyMatch(u -> u.getUserId().equals(10)));
    }
}
