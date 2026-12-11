package com.group7.evr.service.impl;

import com.group7.evr.config.JwtTokenService;
import com.group7.evr.dto.UserRegistrationRequest;
import com.group7.evr.entity.AuditLog;
import com.group7.evr.entity.CustomerRiskFlag;
import com.group7.evr.entity.User;
import com.group7.evr.enums.UserRole;
import com.group7.evr.enums.UserStatus;
import com.group7.evr.repository.AuditLogRepository;
import com.group7.evr.repository.CustomerRiskFlagRepository;
import com.group7.evr.repository.UserRepository;
import com.group7.evr.service.EmailService;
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
import java.sql.Date;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {
    private static final long MAX_UPLOAD_BYTES = 5L * 1024L * 1024L;
    private static final long OTP_EXPIRY_MINUTES = 10L;
    private static final java.security.SecureRandom SECURE_RANDOM = new java.security.SecureRandom();
    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp");
    private static final Set<String> ALLOWED_IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");

    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final CustomerRiskFlagRepository customerRiskFlagRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    private final Path uploadDir = Paths.get("uploads");

    @Value("${app.auth.verification-url:http://localhost:8080/api/users/verify-email}")
    private String verificationEndpoint = "http://localhost:8080/api/users/verify-email";

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    @Value("${app.auth.auto-activate-without-smtp:false}")
    private boolean autoActivateWithoutSmtp = false;

    @Override
    @Transactional
    public User register(UserRegistrationRequest request,
                         MultipartFile personalIdImage,
                         MultipartFile licenseImage) throws IOException {
        String normalizedEmail = normalizeEmail(request.getEmail());
        if (!StringUtils.hasText(normalizedEmail)) {
            throw new IllegalArgumentException("Email là bắt buộc");
        }
        if (findUserByEmail(normalizedEmail) != null) {
            throw new IllegalStateException("Email đã được đăng ký. Vui lòng sử dụng email khác.");
        }

        boolean smtpConfigured = StringUtils.hasText(mailUsername) && StringUtils.hasText(mailPassword);

        User user = new User();
        user.setRole(UserRole.CUSTOMER);
        user.setName(request.getName() != null ? request.getName().trim() : null);
        user.setEmail(normalizedEmail);
        user.setPhone(request.getPhone() != null ? request.getPhone().trim() : null);
        user.setAddress(request.getAddress() != null ? request.getAddress().trim() : null);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        if (smtpConfigured) {
            user.setStatus(UserStatus.PENDING_VERIFICATION);
            user.setEmailVerified(Boolean.FALSE);
            user.setVerificationToken(generateOtpCode());
            user.setVerificationTokenExpiry(LocalDateTime.now().plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        } else if (autoActivateWithoutSmtp) {
            user.setStatus(UserStatus.ACTIVE);
            user.setEmailVerified(Boolean.TRUE);
            user.setVerifiedAt(LocalDateTime.now());
            user.setVerificationToken(null);
            user.setVerificationTokenExpiry(null);
        } else {
            user.setStatus(UserStatus.PENDING_VERIFICATION);
            user.setEmailVerified(Boolean.FALSE);
            user.setVerificationToken(UUID.randomUUID().toString());
            user.setVerificationTokenExpiry(LocalDateTime.now().plus(24, ChronoUnit.HOURS));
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

        if (smtpConfigured) {
            emailService.sendRegistrationConfirmation(savedUser, savedUser.getVerificationToken());
        } else if (!autoActivateWithoutSmtp) {
            String verificationLink = buildVerificationLink(savedUser.getVerificationToken());
            emailService.sendRegistrationConfirmation(savedUser, verificationLink);
        }
        return sanitizeUserData(savedUser);
    }

    private String generateOtpCode() {
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    @Override
    @Transactional
    public User verifyOtp(String email, String otp) {
        String normalizedEmail = normalizeEmail(email);
        if (!StringUtils.hasText(normalizedEmail) || !StringUtils.hasText(otp)) {
            throw new IllegalArgumentException("Vui lòng nhập đầy đủ email và mã OTP 6 chữ số");
        }
        User user = findUserByEmail(normalizedEmail);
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
    public void resendOtp(String email) {
        String normalizedEmail = normalizeEmail(email);
        if (!StringUtils.hasText(normalizedEmail)) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ email.");
        }
        User user = findUserByEmail(normalizedEmail);
        if (user == null) {
            throw new IllegalArgumentException("Không tìm thấy tài khoản với email này.");
        }
        if (Boolean.TRUE.equals(user.getEmailVerified()) && UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new IllegalStateException("Tài khoản đã được xác thực. Bạn có thể đăng nhập ngay.");
        }
        String newOtp = generateOtpCode();
        user.setVerificationToken(newOtp);
        user.setVerificationTokenExpiry(LocalDateTime.now().plus(OTP_EXPIRY_MINUTES, ChronoUnit.MINUTES));
        User saved = userRepository.save(user);
        logAudit(saved, "Resent OTP verification code");
        emailService.sendRegistrationConfirmation(saved, newOtp);
    }

    @Override
    @Transactional
    public void resendVerificationEmail(String email) {
        String normalizedEmail = normalizeEmail(email);
        if (!StringUtils.hasText(normalizedEmail)) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ email.");
        }
        User user = findUserByEmail(normalizedEmail);
        if (user == null) {
            throw new IllegalArgumentException("Không tìm thấy tài khoản với email này.");
        }
        if (Boolean.TRUE.equals(user.getEmailVerified()) && UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new IllegalStateException("Tài khoản này đã được xác thực. Bạn có thể đăng nhập ngay.");
        }
        if (UserStatus.SUSPENDED.equals(user.getStatus()) || UserStatus.DELETED.equals(user.getStatus())) {
            throw new IllegalStateException("Tài khoản hiện đang bị khóa hoặc đã bị xóa.");
        }

        user.setVerificationToken(UUID.randomUUID().toString());
        user.setVerificationTokenExpiry(LocalDateTime.now().plus(24, ChronoUnit.HOURS));
        User saved = userRepository.save(user);
        logAudit(saved, "Resent verification email");
        emailService.sendRegistrationConfirmation(saved, buildVerificationLink(saved.getVerificationToken()));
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
        return sanitizeUserData(saved);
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
        User saved = userRepository.save(user);
        logAudit(staff != null ? staff : saved, "Verified user " + userId);
        return sanitizeUserData(saved);
    }

    private String saveFile(MultipartFile file) throws IOException {
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Kích thước tệp tải lên không được vượt quá 5 MB.");
        }

        String contentType = file.getContentType();
        if (contentType != null && !ALLOWED_IMAGE_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Chỉ chấp nhận tệp ảnh định dạng JPG, PNG hoặc WEBP.");
        }

        String rawName = Objects.requireNonNullElse(file.getOriginalFilename(), "document.jpg");
        String baseName = Paths.get(rawName).getFileName().toString();
        String safeName = baseName.replaceAll("[^a-zA-Z0-9._-]", "_");
        String lowerName = safeName.toLowerCase(Locale.ROOT);
        boolean validExtension = ALLOWED_IMAGE_EXTENSIONS.stream().anyMatch(lowerName::endsWith);
        if (!validExtension) {
            throw new IllegalArgumentException("Phần mở rộng tệp phải là .jpg, .jpeg, .png hoặc .webp.");
        }

        Path baseDir = uploadDir.toAbsolutePath().normalize();
        Files.createDirectories(baseDir);
        String fileName = UUID.randomUUID() + "_" + safeName;
        Path path = baseDir.resolve(fileName).normalize();
        if (!path.startsWith(baseDir)) {
            throw new SecurityException("Đường dẫn tệp không hợp lệ.");
        }
        Files.write(path, file.getBytes());
        return "/uploads/" + fileName;
    }

    private String buildVerificationLink(String token) {
        String endpoint = StringUtils.hasText(verificationEndpoint)
                ? verificationEndpoint
                : "http://localhost:8080/api/users/verify-email";
        return UriComponentsBuilder
                .fromUriString(endpoint)
                .queryParam("token", token)
                .build()
                .toUriString();
    }

    private String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private User findUserByEmail(String normalizedEmail) {
        if (!StringUtils.hasText(normalizedEmail)) {
            return null;
        }
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail);
        return user != null ? user : userRepository.findByEmail(normalizedEmail);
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
        String normalizedEmail = normalizeEmail(email);
        if (!StringUtils.hasText(normalizedEmail) || !StringUtils.hasText(password)) {
            throw new IllegalArgumentException("Email và mật khẩu là bắt buộc");
        }

        User user = findUserByEmail(normalizedEmail);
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
    public User updateUser(Integer userId, User userUpdates) {
        User existingUser = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));
        
        // If updating a staff user, use updateStaff method
        if (UserRole.STAFF.equals(existingUser.getRole())) {
            return updateStaff(userId, userUpdates);
        }
        
        // Update allowed profile fields only (status/role changes require dedicated admin endpoints)
        if (userUpdates.getName() != null) {
            existingUser.setName(userUpdates.getName().trim());
        }
        if (userUpdates.getPhone() != null) {
            existingUser.setPhone(userUpdates.getPhone().trim());
        }
        if (userUpdates.getAddress() != null) {
            existingUser.setAddress(userUpdates.getAddress().trim());
        }
        if (userUpdates.getEmail() != null) {
            String normalizedEmail = normalizeEmail(userUpdates.getEmail());
            if (StringUtils.hasText(normalizedEmail)
                    && !normalizedEmail.equalsIgnoreCase(existingUser.getEmail())
                    && userRepository.existsByEmailIgnoreCaseAndUserIdNot(normalizedEmail, userId)) {
                throw new IllegalStateException("Email đã được sử dụng bởi tài khoản khác.");
            }
            existingUser.setEmail(normalizedEmail);
        }
        if (userUpdates.getDateOfBirth() != null) {
            existingUser.setDateOfBirth(userUpdates.getDateOfBirth());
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
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu mới không được trùng với mật khẩu hiện tại");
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
        // Don't include password hash or verification tokens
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
        List<CustomerRiskFlag> flags = customerRiskFlagRepository != null
                ? customerRiskFlagRepository.findAll()
                : java.util.Collections.emptyList();
        Set<Integer> flaggedCustomerIds = flags == null
                ? java.util.Collections.emptySet()
                : flags.stream()
                        .map(flag -> flag.getCustomer() != null ? flag.getCustomer().getUserId() : null)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());

        return userRepository.findAll().stream()
                .filter(user -> UserRole.CUSTOMER.equals(user.getRole()))
                .filter(user -> flaggedCustomerIds.contains(user.getUserId())
                        || UserStatus.SUSPENDED.equals(user.getStatus()))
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
        String normalizedEmail = normalizeEmail(staff.getEmail());
        if (!StringUtils.hasText(normalizedEmail)) {
            throw new RuntimeException("Staff email is required");
        }
        if (findUserByEmail(normalizedEmail) != null) {
            throw new IllegalStateException("Email nhân viên đã tồn tại trong hệ thống.");
        }

        staff.setName(staff.getName().trim());
        staff.setEmail(normalizedEmail);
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

