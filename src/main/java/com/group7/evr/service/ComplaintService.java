package com.group7.evr.service;

import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.User;
import com.group7.evr.enums.ComplaintStatus;

import java.util.List;

public interface ComplaintService {
    Feedback createComplaint(Feedback complaint, User user);

    List<Feedback> getUserComplaints(Integer userId);

    Feedback getComplaintById(Integer id);

    Feedback respondToComplaint(Integer complaintId, String response, ComplaintStatus status, User admin);
}
