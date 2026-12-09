package com.group7.evr.service.impl;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.IssueReport;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;
import com.group7.evr.service.EmailService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;
    private final EmailTemplateProvider templateProvider;

    @Value("${app.mail.from:no-reply@evr.vn}")
    private String defaultSender;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${app.mail.registration-subject:Chào mừng đến EVR}")
    private String registrationSubject;

    @Value("${app.mail.contract-subject:Xác nhận hợp đồng thuê xe EVR}")
    private String contractSubject;

    @Value("${app.mail.contract-denial-subject:Thông báo từ chối hợp đồng thuê xe EVR}")
    private String contractDenialSubject;

    @Value("${app.mail.booking-subject:Xác nhận đặt lịch trạm sạc EVR}")
    private String bookingSubject;

    @Value("${app.mail.complaint-response-subject:Phản hồi khiếu nại từ EVR}")
    private String complaintResponseSubject;

    @Override
    public void sendRegistrationConfirmation(User user, String verificationLink) {
        if (user == null || !StringUtils.hasText(user.getEmail())) {
            log.warn("Skip sending registration email because user email is missing");
            return;
        }
        log.info("Email verification link for {}: {}", user.getEmail(), verificationLink);
        sendPlainText(user.getEmail(), registrationSubject, templateProvider.buildRegistrationContent(user, verificationLink));
    }

    @Override
    public void sendContractConfirmation(Contract contract) {
        if (contract == null || contract.getUser() == null || !StringUtils.hasText(contract.getUser().getEmail())) {
            log.warn("Skip sending contract confirmation email because user email is missing");
            return;
        }
        String subject = contract.getContractId() != null
                ? String.format("Xác nhận hợp đồng thuê xe EVR - Hợp đồng #%d", contract.getContractId())
                : contractSubject;
        sendPlainText(contract.getUser().getEmail(), subject, templateProvider.buildContractConfirmationContent(contract));
    }

    @Override
    public void sendContractDenial(Contract contract, String reason) {
        if (contract == null || contract.getUser() == null || !StringUtils.hasText(contract.getUser().getEmail())) {
            log.warn("Skip sending contract denial email because user email is missing");
            return;
        }
        sendPlainText(contract.getUser().getEmail(), contractDenialSubject, templateProvider.buildContractDenialContent(contract, reason));
    }

    @Override
    public void sendBookingConfirmation(Booking booking) {
        if (booking == null || booking.getUser() == null || !StringUtils.hasText(booking.getUser().getEmail())) {
            log.warn("Skip sending charging booking confirmation email because user email is missing");
            return;
        }
        String subject = booking.getBookingId() != null
                ? String.format("Xác nhận đặt lịch trạm sạc EVR - Booking #%d", booking.getBookingId())
                : bookingSubject;
        sendPlainText(booking.getUser().getEmail(), subject, templateProvider.buildBookingConfirmationContent(booking));
    }

    @Override
    public void sendComplaintResponse(Feedback complaint) {
        if (complaint == null || complaint.getUser() == null || !StringUtils.hasText(complaint.getUser().getEmail())) {
            log.warn("Skip sending complaint response email because user email is missing");
            return;
        }
        sendPlainText(complaint.getUser().getEmail(), complaintResponseSubject, templateProvider.buildComplaintResponseContent(complaint));
    }

    @Override
    public void sendVehicleIssueNotification(User staff, Station station, IssueReport issueReport) {
        if (staff == null || !StringUtils.hasText(staff.getEmail()) || issueReport == null) {
            return;
        }
        String plate = issueReport.getVehicle() != null ? issueReport.getVehicle().getPlateNumber() : "N/A";
        String stationName = station != null ? station.getName() : "EVR Station";
        String subject = String.format("[EVR Cảnh báo sự cố] Xe %s — %s (%s)",
                plate,
                issueReport.getIssueCategory(),
                issueReport.getPriority());
        String body = String.format(
                "Xin chào %s,%n%nCó một báo cáo sự cố xe mới tại %s:%n- Mã báo cáo: #%s%n- Biển số xe: %s%n- Phân loại: %s%n- Mức độ ưu tiên: %s%n- Mô tả: %s%n%nVui lòng kiểm tra và tạo phiếu bảo trì nếu cần.%nEVR Fleet Operations",
                staff.getName() != null ? staff.getName() : "Nhân viên trạm",
                stationName,
                issueReport.getIssueReportId(),
                plate,
                issueReport.getIssueCategory(),
                issueReport.getPriority(),
                issueReport.getDescription() != null ? issueReport.getDescription() : "(Không có mô tả)"
        );
        sendPlainText(staff.getEmail(), subject, body);
    }

    private void sendPlainText(String to, String subject, String body) {
        if (!StringUtils.hasText(mailUsername)) {
            log.warn("SMTP not configured (MAIL_USERNAME empty); skipping outbound email '{}' to {}", subject, to);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(to);
            helper.setFrom(defaultSender);
            helper.setSubject(subject);
            helper.setText(body, false);
            mailSender.send(message);
            log.info("Sent email '{}' to {}", subject, to);
        } catch (MailException | MessagingException ex) {
            log.error("Failed to send email '{}' to {}", subject, to, ex);
        }
    }
}
