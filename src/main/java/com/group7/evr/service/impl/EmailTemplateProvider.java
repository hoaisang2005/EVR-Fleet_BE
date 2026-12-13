package com.group7.evr.service.impl;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.User;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class EmailTemplateProvider {

    public String buildRegistrationContent(User user, String otpCode) {
        String name = StringUtils.hasText(user.getName()) ? escapeHtml(user.getName()) : "bạn";
        String safeCode = StringUtils.hasText(otpCode) ? escapeHtml(otpCode) : "";
        return """
                <div style="font-family: 'Segoe UI', Arial, sans-serif; max-width: 520px; margin: 0 auto; padding: 24px; background: #f8fafc; border-radius: 12px; color: #0f172a;">
                  <div style="background: #ffffff; padding: 28px; border-radius: 10px; border: 1px solid #e2e8f0;">
                    <h2 style="margin: 0 0 12px; color: #0f766e;">EVR Fleet — Xác thực tài khoản</h2>
                    <p style="margin: 0 0 16px; line-height: 1.6;">Xin chào <strong>%s</strong>,</p>
                    <p style="margin: 0 0 18px; line-height: 1.6;">Cảm ơn bạn đã đăng ký tài khoản tại <strong>EVR Fleet</strong>. Vui lòng nhập mã OTP 6 chữ số bên dưới vào trang xác thực để kích hoạt tài khoản:</p>
                    <div style="text-align: center; margin: 24px 0;">
                      <span style="display: inline-block; font-size: 32px; font-weight: 700; letter-spacing: 8px; padding: 14px 28px; background: #f0fdfa; color: #0f766e; border: 2px dashed #14b8a6; border-radius: 10px;">%s</span>
                    </div>
                    <p style="margin: 0 0 10px; font-size: 13px; color: #475569;">Mã OTP có hiệu lực trong <strong>10 phút</strong>. Tuyệt đối không chia sẻ mã này cho người khác.</p>
                    <p style="margin: 0; font-size: 13px; color: #64748b;">Nếu bạn không thực hiện đăng ký, vui lòng bỏ qua email này.</p>
                    <hr style="border: none; border-top: 1px solid #e2e8f0; margin: 20px 0;" />
                    <p style="margin: 0; font-size: 12px; color: #94a3b8;">Trân trọng,<br/>Đội ngũ EVR Fleet</p>
                  </div>
                </div>
                """.formatted(name, safeCode);
    }

    private String escapeHtml(String input) {
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public String buildContractConfirmationContent(Contract contract) {
        String name = contract.getUser() != null && StringUtils.hasText(contract.getUser().getName())
                ? contract.getUser().getName() : "bạn";
        String vehicle = contract.getVehicle() != null && contract.getVehicle().getModel() != null
                ? contract.getVehicle().getModel().getModelName() : "xe EVR";
        String stationName = contract.getStation() != null && StringUtils.hasText(contract.getStation().getName())
                ? contract.getStation().getName() : "trạm EVR";
        String startTime = contract.getStartTime() != null ? contract.getStartTime().toString() : "đang cập nhật";
        String endTime = contract.getEndTime() != null ? contract.getEndTime().toString() : "đang cập nhật";
        String totalPrice = contract.getTotalPrice() != null ? contract.getTotalPrice().toPlainString() : "đang cập nhật";

        return """
                Chào %s,

                EVR đã khởi tạo hợp đồng thuê xe #%d cho bạn thành công.

                • Xe: %s
                • Trạm nhận xe: %s
                • Thời gian nhận: %s
                • Thời gian trả: %s
                • Tổng chi phí dự kiến: %s VND

                Vui lòng mang theo giấy tờ tùy thân và GPLX khi đến trạm ký nhận bàn giao xe.

                Trân trọng,
                Đội ngũ EVR
                """.formatted(name, contract.getContractId(), vehicle, stationName, startTime, endTime, totalPrice);
    }

    public String buildContractDenialContent(Contract contract, String reason) {
        String name = contract.getUser() != null && StringUtils.hasText(contract.getUser().getName())
                ? contract.getUser().getName() : "bạn";
        String vehicle = contract.getVehicle() != null && contract.getVehicle().getModel() != null
                ? contract.getVehicle().getModel().getModelName() : "xe EVR";
        String stationName = contract.getStation() != null && StringUtils.hasText(contract.getStation().getName())
                ? contract.getStation().getName() : "trạm EVR";
        String startTime = contract.getStartTime() != null ? contract.getStartTime().toString() : "đang cập nhật";
        String reasonText = StringUtils.hasText(reason) ? reason : "Không đủ điều kiện để kích hoạt hợp đồng tại thời điểm này.";

        return """
                Chào %s,

                Rất tiếc, hợp đồng thuê xe #%d của bạn đã bị từ chối.

                • Xe: %s
                • Trạm nhận xe: %s
                • Thời gian nhận: %s
                • Lý do: %s

                Nếu bạn có bất kỳ thắc mắc nào, vui lòng liên hệ đội ngũ EVR để được hỗ trợ.

                Trân trọng,
                Đội ngũ EVR
                """.formatted(name, contract.getContractId(), vehicle, stationName, startTime, reasonText);
    }

    public String buildBookingConfirmationContent(Booking booking) {
        String name = booking.getUser() != null && StringUtils.hasText(booking.getUser().getName())
                ? booking.getUser().getName() : "bạn";
        String stationName = booking.getStation() != null && StringUtils.hasText(booking.getStation().getName())
                ? booking.getStation().getName() : "trạm sạc EVR";
        String portCode = booking.getPort() != null && StringUtils.hasText(booking.getPort().getPortCode())
                ? booking.getPort().getPortCode() : "Trụ sạc EVR";
        String startTime = booking.getStartTime() != null ? booking.getStartTime().toString() : "đang cập nhật";
        String endTime = booking.getEndTime() != null ? booking.getEndTime().toString() : "đang cập nhật";
        String estimated = booking.getEstimatedPrice() != null ? booking.getEstimatedPrice().toPlainString() : "0";

        return """
                Chào %s,

                EVR đã xác nhận lịch đặt trạm sạc #%d của bạn thành công.

                • Trạm sạc: %s
                • Trụ sạc: %s
                • Biển số xe: %s
                • Khung giờ: %s — %s
                • Phí giữ chỗ dự kiến: %s VND (chưa gồm điện năng kWh thực tế)

                Vui lòng đến đúng giờ để nhân viên hỗ trợ bắt đầu phiên sạc.

                Trân trọng,
                Đội ngũ EVR
                """.formatted(name, booking.getBookingId(), stationName, portCode, booking.getVehiclePlate(), startTime, endTime, estimated);
    }

    public String buildComplaintResponseContent(Feedback complaint) {
        String name = complaint.getUser() != null && StringUtils.hasText(complaint.getUser().getName())
                ? complaint.getUser().getName() : "bạn";
        String complaintId = complaint.getFeedbackId() != null ? String.valueOf(complaint.getFeedbackId()) : "N/A";
        String issueDescription = StringUtils.hasText(complaint.getComment()) ? complaint.getComment() : "không có mô tả";
        String adminResponse = StringUtils.hasText(complaint.getAdminResponse()) ? complaint.getAdminResponse() : "Đang xử lý";
        String status = complaint.getStatus() != null ? complaint.getStatus().getValue() : "Đang xử lý";
        String adminName = complaint.getRespondedByAdmin() != null && StringUtils.hasText(complaint.getRespondedByAdmin().getName())
                ? complaint.getRespondedByAdmin().getName() : "Quản trị viên EVR";
        String respondedAt = complaint.getRespondedAt() != null ? complaint.getRespondedAt().toString() : "vừa xong";

        return """
                Chào %s,

                Chúng tôi đã xem xét khiếu nại #%s của bạn và có phản hồi như sau:

                Khiếu nại của bạn:
                %s

                Phản hồi từ EVR:
                %s

                Trạng thái: %s
                Phản hồi bởi: %s
                Thời gian phản hồi: %s

                Trân trọng,
                Đội ngũ EVR
                """.formatted(name, complaintId, issueDescription, adminResponse, status, adminName, respondedAt);
    }
}
