package com.group7.evr.repository;

import com.group7.evr.entity.Contract;
import com.group7.evr.enums.ContractStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface ContractRepository extends JpaRepository<Contract, Integer> {
    List<Contract> findByUserUserId(Integer userId);
    List<Contract> findByStationStationId(Integer stationId);
    List<Contract> findByStationStationIdAndStatusIn(Integer stationId, Collection<ContractStatus> statuses);
    List<Contract> findByStatus(ContractStatus status);
    List<Contract> findByVehicleVehicleId(Integer vehicleId);
    List<Contract> findByStaffUserId(Integer staffId);

    List<Contract> findByVehicleVehicleIdAndStatusInOrderByStartTimeAsc(
            Integer vehicleId,
            Collection<ContractStatus> statuses
    );

    @Query("""
        SELECT c
        FROM Contract c
        WHERE c.vehicle.vehicleId = :vehicleId
          AND c.status IN :statuses
          AND c.startTime < :endTime
          AND c.endTime > :startTime
        ORDER BY c.startTime ASC
    """)
    List<Contract> findConflictingContracts(
            @Param("vehicleId") Integer vehicleId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("statuses") Collection<ContractStatus> statuses
    );

    @Query("""
        SELECT c
        FROM Contract c
        WHERE c.vehicle.vehicleId = :vehicleId
          AND c.contractId <> :excludeContractId
          AND c.status IN :statuses
          AND c.startTime < :endTime
          AND c.endTime > :startTime
        ORDER BY c.startTime ASC
    """)
    List<Contract> findConflictingContractsExcludingContract(
            @Param("vehicleId") Integer vehicleId,
            @Param("excludeContractId") Integer excludeContractId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("statuses") Collection<ContractStatus> statuses
    );
}
