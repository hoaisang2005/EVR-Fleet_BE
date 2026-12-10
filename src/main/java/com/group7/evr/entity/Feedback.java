package com.group7.evr.entity;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.group7.evr.enums.ComplaintStatus;
import com.group7.evr.enums.FeedbackCategory;
import com.group7.evr.enums.FeedbackType;
import com.group7.evr.enums.converter.ComplaintStatusConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Unified Feedback entity supporting both Customer Reviews (FeedbackType.REVIEW)
 * and Customer/Staff Complaints (FeedbackType.COMPLAINT).
 */
@Data
@Entity
@Table(name = "Feedback")
public class Feedback {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "FeedbackID")
    private Integer feedbackId;

    @ManyToOne
    @JoinColumn(name = "ContractID")
    private Contract contract;

    @ManyToOne
    @JoinColumn(name = "UserID")
    private User user;

    @ManyToOne
    @JoinColumn(name = "StaffID")
    private User staff;

    @Enumerated(EnumType.STRING)
    @Column(name = "FeedbackType", length = 20, nullable = false)
    private FeedbackType type = FeedbackType.REVIEW;

    @Enumerated(EnumType.STRING)
    @Column(name = "Category", length = 30)
    private FeedbackCategory category;

    @Column(name = "Stars")
    private Integer stars;

    @Column(name = "Comment", columnDefinition = "NVARCHAR(MAX)")
    private String comment;

    @Convert(converter = ComplaintStatusConverter.class)
    @Column(name = "Status", length = 30)
    private ComplaintStatus status;

    @Column(name = "AdminResponse", columnDefinition = "NVARCHAR(MAX)")
    private String adminResponse;

    @Column(name = "RespondedAt")
    private LocalDateTime respondedAt;

    @ManyToOne
    @JoinColumn(name = "RespondedByAdminID")
    private User respondedByAdmin;

    @Column(name = "CreatedAt")
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * Compatibility alias for complaint consumers expecting complaintId.
     */
    @JsonGetter("complaintId")
    public Integer getComplaintId() {
        return feedbackId;
    }

    /**
     * Compatibility alias for complaint consumers reading/writing issueDescription.
     */
    @JsonGetter("issueDescription")
    public String getIssueDescription() {
        return comment;
    }

    @JsonSetter("issueDescription")
    public void setIssueDescription(String issueDescription) {
        if (issueDescription != null) {
            this.comment = issueDescription;
        }
    }
}
