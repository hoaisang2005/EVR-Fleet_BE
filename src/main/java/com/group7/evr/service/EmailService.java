package com.group7.evr.service;

import com.group7.evr.entity.Booking;
import com.group7.evr.entity.Contract;
import com.group7.evr.entity.Feedback;
import com.group7.evr.entity.IssueReport;
import com.group7.evr.entity.Station;
import com.group7.evr.entity.User;

public interface EmailService {
    void sendRegistrationConfirmation(User user, String verificationLink);

    /**
     * Vehicle rental contract confirmation email.
     */
    void sendContractConfirmation(Contract contract);

    /**
     * Vehicle rental contract denial notification email.
     */
    void sendContractDenial(Contract contract, String reason);

    /**
     * Charging station booking confirmation email.
     */
    void sendBookingConfirmation(Booking booking);

    void sendComplaintResponse(Feedback complaint);

    void sendVehicleIssueNotification(User staff, Station station, IssueReport issueReport);
}
