package com.group7.evr.service;

import com.group7.evr.entity.Contract;
import com.group7.evr.entity.User;

import java.util.List;
import java.util.Map;

public interface ContractService {
    Contract createContract(Contract contract, User user);
    Contract createContract(Contract contract, User user, String depositMethod);
    Contract getContractById(Integer contractId);
    List<Map<String, Object>> getVehicleBookedSlots(Integer vehicleId);
    Contract checkInContract(Integer contractId, User user, User staff);
    Contract returnVehicle(Integer contractId, User user, User staff, Double batteryLevel);
    List<Contract> getUserContracts(Integer userId);
    Map<String, Object> getUserContractsWithFilters(Integer userId, String status, String fromDate, String toDate, int page, int size);
    Contract modifyContract(Integer contractId, Contract updates, User actor);
    Contract cancelContract(Integer contractId, User actor);
    Contract denyContract(Integer contractId, User staff, String reason);
    Map<String, Object> settleContract(Integer contractId, User actor, String paymentMethod);
    default Map<String, Object> settleContract(Integer contractId, User actor, String paymentMethod, boolean applyDeposit) {
        return settleContract(contractId, actor, paymentMethod);
    }
    List<Contract> getCheckInQueue(Integer staffId);
    List<Contract> getReturnQueue(Integer staffId);
    Map<String, Object> getStaffContractsWithDetails(Integer staffId);
    Map<String, Object> getAllContractsForAdmin(Integer stationId, String status);
    Map<String, Object> getContractFullDetails(Integer contractId);
    Map<String, Object> getUserAnalytics(Integer userId);
    Map<String, Object> getAdvancedUserAnalytics(Integer userId);
}
