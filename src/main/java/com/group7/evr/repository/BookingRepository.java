package com.group7.evr.repository;

import com.group7.evr.entity.Booking;
import com.group7.evr.enums.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository for Charging Station Bookings / Registrations & Sessions.
 */
@Repository
public interface BookingRepository extends JpaRepository<Booking, Integer> {
    List<Booking> findByUserUserId(Integer userId);
    List<Booking> findByUserUserIdOrderByCreatedAtDesc(Integer userId);
    List<Booking> findByUserUserIdAndBookingStatusIn(Integer userId, Collection<BookingStatus> statuses);
    List<Booking> findByStationStationId(Integer stationId);
    List<Booking> findByStationStationIdAndBookingStatusIn(Integer stationId, Collection<BookingStatus> statuses);
    List<Booking> findByBookingStatus(BookingStatus status);
    List<Booking> findByPortPortId(Integer portId);
    List<Booking> findByStaffUserId(Integer staffId);
    List<Booking> findByVehicleVehicleIdOrderByStartTimeDesc(Integer vehicleId);
    List<Booking> findByVehicleVehicleIdAndBookingStatusIn(Integer vehicleId, Collection<BookingStatus> statuses);
    List<Booking> findByContractContractIdAndBookingStatusIn(Integer contractId, Collection<BookingStatus> statuses);
    Optional<Booking> findByRegistrationCodeIgnoreCase(String registrationCode);
    Optional<Booking> findByQrCodeToken(String qrCodeToken);

    List<Booking> findByBookingStatusAndHoldExpiresAtBefore(BookingStatus status, LocalDateTime cutoff);

    List<Booking> findByPortPortIdAndBookingStatusInOrderByStartTimeAsc(
            Integer portId,
            Collection<BookingStatus> statuses
    );

    @Query("""
        SELECT b
        FROM Booking b
        WHERE b.port.portId = :portId
          AND b.bookingStatus IN :statuses
          AND b.startTime < :endTime
          AND b.endTime > :startTime
        ORDER BY b.startTime ASC
    """)
    List<Booking> findOverlappingPortBookings(
            @Param("portId") Integer portId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("statuses") Collection<BookingStatus> statuses
    );

    @Query("""
        SELECT b
        FROM Booking b
        WHERE b.port.portId = :portId
          AND b.bookingId <> :excludeBookingId
          AND b.bookingStatus IN :statuses
          AND b.startTime < :endTime
          AND b.endTime > :startTime
        ORDER BY b.startTime ASC
    """)
    List<Booking> findOverlappingPortBookingsExcluding(
            @Param("portId") Integer portId,
            @Param("excludeBookingId") Integer excludeBookingId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("statuses") Collection<BookingStatus> statuses
    );

    @Query("""
        SELECT b
        FROM Booking b
        WHERE b.vehicle.vehicleId = :vehicleId
          AND b.bookingStatus IN :statuses
          AND b.startTime < :endTime
          AND b.endTime > :startTime
        ORDER BY b.startTime ASC
    """)
    List<Booking> findOverlappingVehicleBookings(
            @Param("vehicleId") Integer vehicleId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("statuses") Collection<BookingStatus> statuses
    );

    @Query("""
        SELECT b
        FROM Booking b
        WHERE b.port.portId = :portId
          AND b.bookingId <> :excludeBookingId
          AND b.bookingStatus IN :statuses
          AND b.startTime >= :afterTime
        ORDER BY b.startTime ASC
    """)
    List<Booking> findUpcomingPortBookingsAfter(
            @Param("portId") Integer portId,
            @Param("excludeBookingId") Integer excludeBookingId,
            @Param("afterTime") LocalDateTime afterTime,
            @Param("statuses") Collection<BookingStatus> statuses
    );
}
