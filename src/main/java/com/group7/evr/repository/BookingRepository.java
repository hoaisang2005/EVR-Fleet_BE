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

/**
 * Repository for Charging Station Bookings.
 */
@Repository
public interface BookingRepository extends JpaRepository<Booking, Integer> {
    List<Booking> findByUserUserId(Integer userId);
    List<Booking> findByStationStationId(Integer stationId);
    List<Booking> findByStationStationIdAndBookingStatusIn(Integer stationId, Collection<BookingStatus> statuses);
    List<Booking> findByBookingStatus(BookingStatus status);
    List<Booking> findByPortPortId(Integer portId);
    List<Booking> findByStaffUserId(Integer staffId);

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
}
