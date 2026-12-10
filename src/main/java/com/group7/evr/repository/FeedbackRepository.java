package com.group7.evr.repository;

import com.group7.evr.entity.Feedback;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.FeedbackType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FeedbackRepository extends JpaRepository<Feedback, Integer> {
    List<Feedback> findByUserUserId(Integer userId);
    List<Feedback> findByUserUserIdAndType(Integer userId, FeedbackType type);
    List<Feedback> findByContractContractId(Integer contractId);
    List<Feedback> findByContractContractIdAndType(Integer contractId, FeedbackType type);
    List<Feedback> findByType(FeedbackType type);
    List<Feedback> findByTypeAndStatus(FeedbackType type, ComplaintStatus status);
}
