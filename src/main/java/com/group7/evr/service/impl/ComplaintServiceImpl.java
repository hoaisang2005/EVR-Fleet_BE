package com.group7.evr.service.impl;

import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.User;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.FeedbackType;
import com.group7.evr.repository.ContractRepository;
import com.group7.evr.repository.FeedbackRepository;
import com.group7.evr.service.ComplaintService;
import com.group7.evr.service.EmailService;
import com.group7.evr.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ComplaintServiceImpl implements ComplaintService {
    private final FeedbackRepository feedbackRepository;
    private final ContractRepository contractRepository;
    private final UserService userService;
    private final EmailService emailService;

    @Override
    @Transactional
    public Feedback createComplaint(Feedback complaint, User user) {
        Contract contract = null;

        if (complaint.getContract() != null && complaint.getContract().getContractId() != null) {
            contract = contractRepository.findById(complaint.getContract().getContractId())
                    .orElse(null);
        }

        if (contract == null) {
            throw new RuntimeException("Không tìm thấy hợp đồng thuê xe tương ứng");
        }

        if (contract.getUser() == null || !contract.getUser().getUserId().equals(user.getUserId())) {
            throw new RuntimeException("Hợp đồng này không thuộc về tài khoản của bạn");
        }

        String description = complaint.getComment() != null ? complaint.getComment().trim() : "";
        if (description.isEmpty()) {
            throw new RuntimeException("Vui lòng nhập mô tả khiếu nại");
        }

        complaint.setUser(user);
        complaint.setContract(contract);
        complaint.setType(FeedbackType.COMPLAINT);
        complaint.setComment(description);
        complaint.setStatus(ComplaintStatus.PENDING);

        Feedback savedComplaint = feedbackRepository.save(complaint);
        log.info("Complaint (Feedback) created successfully with ID: {}", savedComplaint.getFeedbackId());
        return savedComplaint;
    }

    @Override
    public List<Feedback> getUserComplaints(Integer userId) {
        return feedbackRepository.findByUserUserIdAndType(userId, FeedbackType.COMPLAINT);
    }

    @Override
    public Feedback getComplaintById(Integer id) {
        return feedbackRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Complaint not found"));
    }

    @Override
    @Transactional
    public Feedback respondToComplaint(Integer complaintId, String response, ComplaintStatus status, User admin) {
        Feedback complaint = feedbackRepository.findById(complaintId)
                .orElseThrow(() -> new RuntimeException("Complaint not found"));

        if (complaint.getStatus() != ComplaintStatus.PENDING) {
            throw new RuntimeException("Complaint has already been responded to");
        }
        if (response == null || response.trim().isEmpty()) {
            throw new RuntimeException("Response is required");
        }
        if (status == null || status == ComplaintStatus.PENDING) {
            throw new RuntimeException("Valid resolution status is required");
        }

        complaint.setAdminResponse(response);
        complaint.setStatus(status);
        complaint.setRespondedAt(LocalDateTime.now());
        complaint.setRespondedByAdmin(admin);

        Feedback savedComplaint = feedbackRepository.save(complaint);
        userService.logAudit(admin, "Responded to complaint " + complaintId + " with status: " + status);

        try {
            emailService.sendComplaintResponse(savedComplaint);
        } catch (Exception e) {
            log.error("Failed to send complaint response email", e);
        }

        return savedComplaint;
    }
}
