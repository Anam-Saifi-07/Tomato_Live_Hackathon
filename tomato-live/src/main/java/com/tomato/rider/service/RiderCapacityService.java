package com.tomato.rider.service;

import com.tomato.comman.exception.ResourceNotFoundException;
import com.tomato.comman.exception.RiderCapacityConflictException;
import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RiderCapacityService {

    private final RiderRepository riderRepository;

    /**
     * Reserve one delivery slot for a rider.
     */
    @Transactional
    public void reserveDeliverySlot(Long riderId) {

        Rider rider = riderRepository.findByIdForUpdate(riderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Rider not found")
                );

        if (!rider.isOnline()) {
            throw new RiderCapacityConflictException(
                    "Rider is offline"
            );
        }

        if (!rider.isAcceptingOrders()) {
            throw new RiderCapacityConflictException(
                    "Rider is not accepting new orders"
            );
        }

        if (rider.getActiveCount() >= rider.getCapacity()) {
            throw new RiderCapacityConflictException(
                    "Rider has reached maximum delivery capacity"
            );
        }

        // Reserve one slot.
        rider.setActiveCount(rider.getActiveCount() + 1);

        // Recalculate availability.
        rider.setAvailable(
                rider.isAcceptingOrders()
                        && rider.getActiveCount() < rider.getCapacity()
        );

        riderRepository.save(rider);
    }

    /**
     * Release one delivery slot after delivery completion
     * or a valid cancellation.
     */
    @Transactional
    public void releaseDeliverySlot(Long riderId) {

        Rider rider = riderRepository.findByIdForUpdate(riderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Rider not found")
                );

        if (rider.getActiveCount() <= 0) {
            throw new RiderCapacityConflictException(
                    "Rider has no active delivery to release"
            );
        }

        // Release one slot.
        rider.setActiveCount(rider.getActiveCount() - 1);

        // Check whether rider's heartbeat is still fresh.
        boolean heartbeatFresh =
                rider.getLastHeartbeat() != null
                        && rider.getLastHeartbeat().isAfter(
                        LocalDateTime.now().minusSeconds(60)
                );

        // Recalculate dispatch eligibility.
        rider.setAvailable(
                rider.isOnline()
                        && rider.isAcceptingOrders()
                        && heartbeatFresh
                        && rider.getActiveCount() < rider.getCapacity()
        );

        riderRepository.save(rider);
    }
}