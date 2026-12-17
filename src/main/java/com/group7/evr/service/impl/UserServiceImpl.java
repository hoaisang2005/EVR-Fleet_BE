package com.group7.evr.service.impl;

import com.group7.evr.config.JwtTokenService;
import com.group7.evr.dto.UserRegistrationRequest;
import com.group7.evr.entity.AuditLog;
import com.group7.evr.entity.User;
import com.group7.evr.enums.UserRole;
import com.group7.evr.enums.UserStatus;
import com.group7.evr.repository.AuditLogRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.GoogleTokenVerifier;
import com.group7.evr.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.sql.Date;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final EmailService emailService;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final long OTP_EXPIRY_MINUTES = 10L;

    private final Path uploadDir = Paths.get("uploads");

    @Value("${app.auth.verification-url:http://localhost:8080/api/users/verify-email}")
    private String verificationEndpoint;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    @Value("${app.auth.expose-dev-otp:false}")
    private boolean exposeDevOtp;

    @Value("${app.auth.google.client-id:}")
    private String googleClientId;

    @Value("${app.auth.google.allow-dev-mock:false}")
    private boolean allowGoogleDevMock;

    private boolean isSmtpConfigured() {
        return StringUtils.hasText(mailUsername) && StringUtils.hasText(mailPassword);
    }

    @Override
    @Transactional
    public User register(UserRegistrationRequest request,
                         MultipartFile personalIdImage,
                         MultipartFile licenseImage) throws IOException {
        if (userRepository.findByEmail(request.getEmail()) != null) {
            throw new RuntimeException("Email already exists");
        }

        boolean smtpConfigured = isSmtpConfigured();
        boolean requireOtpVerification = smtpConfigured || exposeDevOtp;

        User user = new User();
        user.setRole(UserRole.CUSTOMER);
        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setPhone(request.getPhone());
        user.setAddress(request.getAddress());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        if (requireOtpVerification) {
            String otpCode = generateOtpCode();
            user.setStatus(UserStatus.PENDING_VERIFICATION);
            user.setEmailVerified(Boolean.FALSE);
            user.setVerificationToken(otpCode);
            user.setVerificationTokenExpiry(LocalDateTime.now().plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        } else {
            user.setStatus(UserStatus.ACTIVE);
            user.setEmailVerified(Boolean.TRUE);
            user.setVerifiedAt(LocalDateTime.now());
            user.setVerificationToken(null);
            user.setVerificationTokenExpiry(null);
        }
        if (request.getDateOfBirth() != null) {
            user.setDateOfBirth(Date.valueOf(request.getDateOfBirth()));
        }

        if (personalIdImage != null && !personalIdImage.isEmpty()) {
            String personalIdPath = saveFile(personalIdImage);
            user.setPersonalIdImage(personalIdPath);
        }
        if (licenseImage != null && !licenseImage.isEmpty()) {
            String licensePath = saveFile(licenseImage);
            user.setLicenseImage(licensePath);
        }

        User savedUser = userRepository.save(user);
        logAudit(savedUser, "Registered user " + savedUser.getUserId());

        String devOtpToReturn = null;
        if (smtpConfigured) {
            emailService.sendRegistrationConfirmation(savedUser, savedUser.getVerificationToken());
        } else if (exposeDevOtp) {
            devOtpToReturn = savedUser.getVerificationToken();
            log.info("[DEV OTP] SMTP (.env) not configured. Registration OTP for {} is: {}",
                    savedUser.getEmail(), devOtpToReturn);
        } else {
            log.info("SMTP credentials not configured; auto-activated newly registered user {} ({})",
                    savedUser.getUserId(), savedUser.getEmail());
        }
        User sanitized = sanitizeUserData(savedUser);
        sanitized.setDevOtp(devOtpToReturn);
        return sanitized;
    }

    private String generateOtpCode() {
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    @Override
    @Transactional
    public User verifyOtp(String email, String otp) {
        if (!StringUtils.hasText(email) || !StringUtils.hasText(otp)) {
            throw new IllegalArgumentException("Vui lòng nhập đầy đủ email và mã OTP 6 chữ số");
        }
        User user = userRepository.findByEmail(email.trim());
        if (user == null) {
            throw new IllegalArgumentException("Không tìm thấy tài khoản với email này");
        }
        if (Boolean.TRUE.equals(user.getEmailVerified()) && UserStatus.ACTIVE.equals(user.getStatus())) {
            return sanitizeUserData(user);
        }
        if (!StringUtils.hasText(user.getVerificationToken())
                || !user.getVerificationToken().equals(otp.trim())) {
            throw new IllegalArgumentException("Mã OTP không chính xác. Vui lòng kiểm tra lại.");
        }
        if (user.getVerificationTokenExpiry() != null
                && user.getVerificationTokenExpiry().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Mã OTP đã hết hạn. Vui lòng bấm Gửi lại mã OTP.");
        }

        user.setEmailVerified(Boolean.TRUE);
        user.setVerifiedAt(LocalDateTime.now());
        user.setVerificationToken(null);
        user.setVerificationTokenExpiry(null);
        user.setStatus(UserStatus.ACTIVE);

        User saved = userRepository.save(user);
        logAudit(saved, "User verified email via OTP");
        return sanitizeUserData(saved);
    }

    @Override
    @Transactional
    public String resendOtp(String email) {
        if (!StringUtils.hasText(email)) {
            throw new IllegalArgumentException("Vui lòng cung cấp email");
        }
        User user = userRepository.findByEmail(email.trim());
        if (user == null) {
            throw new IllegalArgumentException("Không tìm thấy tài khoản với email này");
        }
        if (Boolean.TRUE.equals(user.getEmailVerified()) && UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new IllegalStateException("Tài khoản này đã được xác thực rồi");
        }
        String newOtp = generateOtpCode();
        user.setVerificationToken(newOtp);
        user.setVerificationTokenExpiry(LocalDateTime.now().plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        User saved = userRepository.save(user);

        if (isSmtpConfigured()) {
            emailService.sendRegistrationConfirmation(saved, newOtp);
            logAudit(saved, "Resent registration OTP via email");
            return null;
        }
        if (exposeDevOtp) {
            log.info("[DEV OTP] SMTP (.env) not configured. Resent OTP for {} is: {}", saved.getEmail(), newOtp);
            logAudit(saved, "Resent registration OTP (dev mode)");
            return newOtp;
        }
        emailService.sendRegistrationConfirmation(saved, newOtp);
        logAudit(saved, "Resent registration OTP");
        return null;
    }

    @Override
    public User verifyEmailToken(String token) {
        if (!StringUtils.hasText(token)) {
            throw new RuntimeException("Invalid verification token");
        }

        User user = userRepository.findByVerificationToken(token);
        if (user == null) {
            throw new RuntimeException("Verification token is invalid or has already been used");
        }

        if (user.getVerificationTokenExpiry() != null && user.getVerificationTokenExpiry().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Verification token has expired");
        }

        user.setEmailVerified(Boolean.TRUE);
        user.setVerifiedAt(LocalDateTime.now());
        user.setVerificationToken(null);
        user.setVerificationTokenExpiry(null);
        user.setStatus(UserStatus.ACTIVE);

        User saved = userRepository.save(user);
        logAudit(saved, "User verified email");
        return saved;
    }

    @Override
    public User verifyUser(Integer userId, User staff) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(Boolean.TRUE);
        if (user.getVerifiedAt() == null) {
            user.setVerifiedAt(LocalDateTime.now());
        }
        user.setVerificationToken(null);
        user.setVerificationTokenExpiry(null);
        logAudit(staff, "Verified user " + userId);
        return userRepository.save(user);
    }

    private String saveFile(MultipartFile file) throws IOException {
        Files.createDirectories(uploadDir);
        String originalName = StringUtils.cleanPath(Objects.requireNonNullElse(file.getOriginalFilename(), "document.jpg"));
        String ext = "";
        int dot = originalName.lastIndexOf('.');
        if (dot >= 0 && dot < originalName.length() - 1) {
            String candidate = originalName.substring(dot).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9.]", "");
            if (candidate.length() >= 2 && candidate.length() <= 6) {
                ext = candidate;
            }
        }
        String fileName = UUID.randomUUID() + (ext.isEmpty() ? ".jpg" : ext);
        Path path = uploadDir.resolve(fileName);
        Files.write(path, file.getBytes());
        return "/uploads/" + fileName;
    }

    @Override
    public void logAudit(User user, String action) {
        AuditLog log = new AuditLog();
        log.setUser(user);
        log.setAction(action);
        log.setTimestamp(LocalDateTime.now());
        auditLogRepository.save(log);
    }

    @Override
    public User getUserById(Integer userId) {
        return userRepository.findById(userId).orElseThrow(() -> new RuntimeException("User not found"));
    }

    @Override
    public Map<String, Object> login(String email, String password) {
        User user = userRepository.findByEmail(email);
        if (user == null) {
            throw new RuntimeException("Invalid email or password");
        }
        
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new RuntimeException("Invalid email or password");
        }
        
        if (!Boolean.TRUE.equals(user.getEmailVerified()) || UserStatus.PENDING_VERIFICATION.equals(user.getStatus())) {
            throw new RuntimeException("Tài khoản chưa được xác thực. Vui lòng kiểm tra email của bạn.");
        }

        if (UserStatus.SUSPENDED.equals(user.getStatus()) || UserStatus.DELETED.equals(user.getStatus())) {
            throw new RuntimeException("Account is not active");
        }
        
        // Generate signed HMAC-SHA256 JWT token
        String token = jwtTokenService.generateToken(user);
        
        Map<String, Object> response = new HashMap<>();
        response.put("token", token);
        response.put("user", sanitizeUserData(user));
        response.put("message", "Login successful");
        
        logAudit(user, "User logged in");
        return response;
    }

    @Override
    public Map<String, Object> getGoogleAuthConfig() {
        boolean googleConfigured = StringUtils.hasText(googleClientId);
        boolean devMockEnabled = !googleConfigured && allowGoogleDevMock;
        Map<String, Object> config = new HashMap<>();
        config.put("enabled", googleConfigured);
        config.put("clientId", googleConfigured ? googleClientId.trim() : "");
        config.put("devMockEnabled", devMockEnabled);
        return config;
    }

    @Override
    @Transactional
    public Map<String, Object> loginWithGoogle(String credential, String devEmail, String devName) {
        boolean googleConfigured = StringUtils.hasText(googleClientId);
        String email;
        String displayName;

        if (googleConfigured) {
            GoogleTokenVerifier.GoogleProfile profile = googleTokenVerifier.verifyIdToken(credential, googleClientId.trim());
            email = profile.email();
            displayName = profile.name();
        } else if (allowGoogleDevMock && StringUtils.hasText(devEmail)) {
            email = devEmail.trim().toLowerCase(java.util.Locale.ROOT);
            if (!email.contains("@") || email.startsWith("@") || email.endsWith("@")) {
                throw new IllegalArgumentException("Địa chỉ email Google không hợp lệ.");
            }
            displayName = StringUtils.hasText(devName)
                    ? devName.trim()
                    : email.substring(0, email.indexOf('@'));
            log.info("[DEV GOOGLE AUTH] Simulating Google Sign-In for {} ({})", displayName, email);
        } else if (!googleConfigured && !allowGoogleDevMock) {
            throw new IllegalStateException("Đăng nhập bằng Google chưa được cấu hình (thiếu GOOGLE_CLIENT_ID trong EVR/.env).");
        } else {
            throw new IllegalArgumentException("Vui lòng chọn tài khoản Google để tiếp tục.");
        }

        User user = userRepository.findByEmail(email);
        boolean isNewUser = false;

        if (user == null) {
            isNewUser = true;
            user = new User();
            user.setRole(UserRole.CUSTOMER);
            user.setName(displayName);
            user.setEmail(email);
            user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            user.setStatus(UserStatus.ACTIVE);
            user.setEmailVerified(Boolean.TRUE);
            user.setVerifiedAt(LocalDateTime.now());
            user = userRepository.save(user);
            logAudit(user, "Registered user via Google Sign-In");
        } else {
            if (UserStatus.SUSPENDED.equals(user.getStatus()) || UserStatus.DELETED.equals(user.getStatus())) {
                throw new IllegalStateException("Tài khoản của bạn đã bị khóa hoặc vô hiệu hóa.");
            }
            boolean dirty = false;
            if (!Boolean.TRUE.equals(user.getEmailVerified()) || UserStatus.PENDING_VERIFICATION.equals(user.getStatus())) {
                user.setEmailVerified(Boolean.TRUE);
                user.setVerifiedAt(LocalDateTime.now());
                user.setVerificationToken(null);
                user.setVerificationTokenExpiry(null);
                user.setStatus(UserStatus.ACTIVE);
                dirty = true;
            }
            if (!StringUtils.hasText(user.getName()) && StringUtils.hasText(displayName)) {
                user.setName(displayName);
                dirty = true;
            }
            if (dirty) {
                user = userRepository.save(user);
            }
        }

        String token = jwtTokenService.generateToken(user);
        Map<String, Object> response = new HashMap<>();
        response.put("token", token);
        response.put("user", sanitizeUserData(user));
        response.put("isNewUser", isNewUser);
        response.put("message", isNewUser
                ? "Đăng ký và đăng nhập bằng Google thành công!"
                : "Đăng nhập bằng Google thành công!");

        logAudit(user, "User logged in via Google");
        return response;
    }

    private static final int MAX_DOCUMENT_IMAGE_LENGTH = 2_000_000;

    private void validateDocumentImage(String value, String fieldLabel) {
        if (!StringUtils.hasText(value)) return;
        String trimmed = value.trim();
        if (trimmed.length() > MAX_DOCUMENT_IMAGE_LENGTH) {
            throw new IllegalArgumentException(fieldLabel + " vượt quá dung lượng tối đa cho phép");
        }
        if (trimmed.startsWith("data:")) {
            if (!trimmed.startsWith("data:image/png;base64,")
                    && !trimmed.startsWith("data:image/jpeg;base64,")
                    && !trimmed.startsWith("data:image/jpg;base64,")
                    && !trimmed.startsWith("data:image/webp;base64,")) {
                throw new IllegalArgumentException(fieldLabel + " chỉ hỗ trợ ảnh PNG, JPG hoặc WEBP");
            }
        } else if (trimmed.length() > 500) {
            throw new IllegalArgumentException(fieldLabel + " không hợp lệ");
        }
    }

    @Override
    public User updateUser(Integer userId, User userUpdates) {
        User existingUser = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));
        
        // If updating a staff user, use updateStaff method
        if (UserRole.STAFF.equals(existingUser.getRole())) {
            return updateStaff(userId, userUpdates);
        }
        
        // Update allowed fields only for non-staff users
        if (userUpdates.getName() != null) {
            existingUser.setName(userUpdates.getName());
        }
        if (userUpdates.getPhone() != null) {
            existingUser.setPhone(userUpdates.getPhone());
        }
        if (userUpdates.getAddress() != null) {
            existingUser.setAddress(userUpdates.getAddress());
        }
        if (userUpdates.getEmail() != null) {
            existingUser.setEmail(userUpdates.getEmail());
        }
        if (userUpdates.getDateOfBirth() != null) {
            existingUser.setDateOfBirth(userUpdates.getDateOfBirth());
        }
        if (userUpdates.getPersonalIdImage() != null) {
            String idImg = userUpdates.getPersonalIdImage().trim();
            if (idImg.isEmpty()) {
                existingUser.setPersonalIdImage(null);
            } else {
                validateDocumentImage(idImg, "Ảnh CCCD/CMND");
                existingUser.setPersonalIdImage(idImg);
            }
        }
        if (userUpdates.getLicenseImage() != null) {
            String licImg = userUpdates.getLicenseImage().trim();
            if (licImg.isEmpty()) {
                existingUser.setLicenseImage(null);
            } else {
                validateDocumentImage(licImg, "Ảnh Giấy phép lái xe");
                existingUser.setLicenseImage(licImg);
            }
        }
        if (userUpdates.getStatus() != null) {
            existingUser.setStatus(userUpdates.getStatus());
        }
        
        User updatedUser = userRepository.save(existingUser);
        logAudit(updatedUser, "Updated user profile " + userId);
        return sanitizeUserData(updatedUser);
    }

    @Override
    public void changePassword(Integer userId, String currentPassword, String newPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (currentPassword == null || currentPassword.isBlank()) {
            throw new RuntimeException("Current password is required");
        }
        if (newPassword == null || newPassword.isBlank()) {
            throw new RuntimeException("New password is required");
        }
        if (user.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new RuntimeException("Current password is incorrect");
        }
        if (newPassword.length() < 6) {
            throw new RuntimeException("New password must be at least 6 characters");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        logAudit(user, "Updated user password");
    }

    private User sanitizeUserData(User user) {
        User sanitized = new User();
        sanitized.setUserId(user.getUserId());
        sanitized.setName(user.getName());
        sanitized.setEmail(user.getEmail());
        sanitized.setPhone(user.getPhone());
        sanitized.setAddress(user.getAddress());
        sanitized.setDateOfBirth(user.getDateOfBirth());
        sanitized.setPersonalIdImage(user.getPersonalIdImage());
        sanitized.setLicenseImage(user.getLicenseImage());
        sanitized.setRole(user.getRole());
        sanitized.setStatus(user.getStatus());
        sanitized.setCreatedAt(user.getCreatedAt());
        sanitized.setEmailVerified(user.getEmailVerified());
        sanitized.setVerifiedAt(user.getVerifiedAt());
        sanitized.setStation(user.getStation());
        // Don't include password hash, personal documents, etc.
        return sanitized;
    }

    @Override
    public Map<String, Object> getAllUsers(int page, int size, String role, String status) {
        List<User> allUsers = userRepository.findAll();

        // Apply filters (support both enum names like CUSTOMER/ACTIVE and display values like Customer/Active)
        List<User> filteredUsers = allUsers.stream()
                .filter(user -> role == null || role.isBlank()
                        || (user.getRole() != null && (user.getRole().name().equalsIgnoreCase(role.trim())
                        || user.getRole().getValue().equalsIgnoreCase(role.trim()))))
                .filter(user -> status == null || status.isBlank()
                        || (user.getStatus() != null && (user.getStatus().name().equalsIgnoreCase(status.trim())
                        || user.getStatus().getValue().equalsIgnoreCase(status.trim()))))
                .toList();

        // Safe pagination bounds
        int safeSize = Math.max(1, size);
        int safePage = Math.max(0, page);
        int start = safePage * safeSize;
        int end = Math.min(start + safeSize, filteredUsers.size());
        List<User> paginatedUsers = start >= filteredUsers.size()
                ? java.util.Collections.emptyList()
                : filteredUsers.subList(start, end);

        Map<String, Object> response = new HashMap<>();
        response.put("users", paginatedUsers);
        response.put("totalCount", filteredUsers.size());
        response.put("page", safePage);
        response.put("size", safeSize);
        response.put("totalPages", (int) Math.ceil((double) filteredUsers.size() / safeSize));

        return response;
    }

    @Override
    public List<User> getRiskUsers() {
        return userRepository.findAll().stream()
                .filter(user -> UserRole.CUSTOMER.equals(user.getRole()))
                .filter(user -> {
                    // Check if user has risk flags (would need to implement risk flag checking)
                    // For now, return users with status != "Active"
                    return !UserStatus.ACTIVE.equals(user.getStatus());
                })
                .toList();
    }

    @Override
    public User updateUserStatus(Integer userId, String status, String reason) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));
        
        // Validate status
        if (!isValidStatus(status)) {
            throw new IllegalArgumentException("Invalid status. Must be: PENDING_VERIFICATION, ACTIVE, SUSPENDED, DELETED");
        }

        String oldStatus = user.getStatus() != null ? user.getStatus().toString() : "UNKNOWN";
        user.setStatus(UserStatus.fromString(status));
        User updatedUser = userRepository.save(user);
        
        logAudit(updatedUser, "Updated user status from " + oldStatus + " to " + status + 
                (reason != null ? " - Reason: " + reason : ""));
        
        return updatedUser;
    }

    private boolean isValidStatus(String status) {
        if (status == null) {
            return false;
        }
        return Arrays.stream(UserStatus.values())
                .anyMatch(userStatus -> userStatus.name().equalsIgnoreCase(status)
                        || userStatus.getValue().equalsIgnoreCase(status));
    }

    @Override
    public User createStaff(User staff) {
        // Validate required fields
        if (staff.getName() == null || staff.getName().trim().isEmpty()) {
            throw new RuntimeException("Staff name is required");
        }
        if (staff.getEmail() == null || staff.getEmail().trim().isEmpty()) {
            throw new RuntimeException("Staff email is required");
        }
        
        // Set staff-specific defaults
        staff.setRole(UserRole.STAFF);
        staff.setStatus(UserStatus.ACTIVE);
        String rawPassword = staff.getPasswordHash();
        if (!StringUtils.hasText(rawPassword)) {
            rawPassword = "default_password_" + System.currentTimeMillis();
        }
        staff.setPasswordHash(passwordEncoder.encode(rawPassword));
        staff.setEmailVerified(Boolean.TRUE);
        staff.setVerifiedAt(LocalDateTime.now());
        
        User savedStaff = userRepository.save(staff);
        logAudit(savedStaff, "Created staff " + savedStaff.getUserId());
        return savedStaff;
    }

    @Override
    public List<User> getStaff(Integer stationId) {
        List<User> allUsers = userRepository.findAll();
        
        return allUsers.stream()
                .filter(user -> UserRole.STAFF.equals(user.getRole()))
                .filter(user -> stationId == null || (user.getStation() != null && user.getStation().getStationId().equals(stationId)))
                .toList();
    }

    @Override
    public User getPrimaryStaffForStation(Integer stationId) {
        if (stationId == null) {
            throw new RuntimeException("Station ID is required to resolve staff");
        }
        return getStaff(stationId).stream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No staff assigned to station " + stationId));
    }

    @Override
    public User updateStaff(Integer staffId, User staffUpdates) {
        User existingStaff = userRepository.findById(staffId)
                .orElseThrow(() -> new RuntimeException("Staff not found"));
        
        if (!UserRole.STAFF.equals(existingStaff.getRole())) {
            throw new RuntimeException("User is not a staff member");
        }
        
        // Update allowed fields
        if (staffUpdates.getName() != null) {
            existingStaff.setName(staffUpdates.getName());
        }
        if (staffUpdates.getPhone() != null) {
            existingStaff.setPhone(staffUpdates.getPhone());
        }
        if (staffUpdates.getAddress() != null) {
            existingStaff.setAddress(staffUpdates.getAddress());
        }
        if (staffUpdates.getEmail() != null) {
            existingStaff.setEmail(staffUpdates.getEmail());
        }
        if (staffUpdates.getDateOfBirth() != null) {
            existingStaff.setDateOfBirth(staffUpdates.getDateOfBirth());
        }
        if (staffUpdates.getStatus() != null) {
            existingStaff.setStatus(staffUpdates.getStatus());
        }
        // Station can be updated, but is not required if not provided (existing station is kept)
        if (staffUpdates.getStation() != null && staffUpdates.getStation().getStationId() != null) {
            existingStaff.setStation(staffUpdates.getStation());
        }
        // Only validate station if it's being removed (set to null explicitly)
        // If station is not in the update, keep the existing one
        
        User updatedStaff = userRepository.save(existingStaff);
        logAudit(updatedStaff, "Updated staff " + staffId);
        return updatedStaff;
    }

    @Override
    public Map<String, Object> deleteStaff(Integer staffId) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new RuntimeException("Staff not found"));
        
        if (!UserRole.STAFF.equals(staff.getRole())) {
            throw new RuntimeException("User is not a staff member");
        }
        
        // Check for active bookings/handovers (would need to implement this check)
        // For now, we'll allow deletion but log a warning
        
        // Soft delete by setting status to 'Inactive'
        staff.setStatus(UserStatus.DELETED);
        userRepository.save(staff);
        
        logAudit(staff, "Deleted staff " + staffId);
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "Staff deleted successfully");
        response.put("staffId", staffId);
        return response;
    }
}

