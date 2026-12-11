package com.group7.evr.service.impl;

import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.User;
import com.group7.evr.enums.FeedbackType;
import com.group7.evr.repository.ContractRepository;
import com.group7.evr.repository.FeedbackRepository;
import com.group7.evr.service.FeedbackService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FeedbackServiceImpl implements FeedbackService {
    @Autowired
    private FeedbackRepository feedbackRepository;
    @Autowired
    private ContractRepository contractRepository;

    @Override
    @Transactional
    public Feedback createFeedback(Feedback feedback, User user) {
        Contract contract = null;

        if (feedback.getContract() != null && feedback.getContract().getContractId() != null) {
            contract = contractRepository.findById(feedback.getContract().getContractId())
                    .orElse(null);
        }

        if (contract == null) {
            throw new RuntimeException("Không tìm thấy hợp đồng thuê xe tương ứng");
        }

        if (contract.getUser() == null || !contract.getUser().getUserId().equals(user.getUserId())) {
            throw new RuntimeException("Hợp đồng này không thuộc về tài khoản của bạn");
        }

        feedback.setUser(user);
        feedback.setContract(contract);
        feedback.setType(FeedbackType.REVIEW);

        if (feedback.getStars() == null || feedback.getStars() < 1 || feedback.getStars() > 5) {
            throw new RuntimeException("Số sao đánh giá phải từ 1 đến 5");
        }

        return feedbackRepository.save(feedback);
    }

    @Override
    public List<Feedback> getUserFeedback(Integer userId) {
        return feedbackRepository.findByUserUserIdAndType(userId, FeedbackType.REVIEW);
    }

    @Override
    public List<Feedback> getContractFeedback(Integer contractId) {
        return feedbackRepository.findByContractContractIdAndType(contractId, FeedbackType.REVIEW);
    }
}
