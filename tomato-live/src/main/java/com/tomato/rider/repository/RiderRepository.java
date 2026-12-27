package com.tomato.rider.repository;

import com.tomato.rider.entity.Rider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
public interface RiderRepository
        extends JpaRepository<Rider, Long> {

    Optional<Rider> findByUserId(Long userId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT r FROM Rider r
        WHERE r.user.id = :userId
        """)
    Optional<Rider> findByUserIdForUpdate(
            @Param("userId") Long userId
    );
    @Query("""
        SELECT r FROM Rider r
        WHERE r.id IN :riderIds
        AND r.online = true
        AND r.available = true
        AND r.activeCount < r.capacity
        """)
    List<Rider> findEligibleRidersByIds(
            @Param("riderIds") Collection<Long> riderIds
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT r FROM Rider r
        WHERE r.online = true
        AND (
            r.lastHeartbeat IS NULL
            OR r.lastHeartbeat < :cutoff
        )
        """)
    List<Rider> findStaleOnlineRidersForUpdate(
            @Param("cutoff") LocalDateTime cutoff
    );
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Rider r WHERE r.id = :riderId")
    Optional<Rider> findByIdForUpdate(@Param("riderId") Long riderId);
}