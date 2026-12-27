package com.tomato.rider.service;

import com.tomato.comman.exception.ForbiddenOperationException;
import com.tomato.comman.exception.ResourceNotFoundException;
import com.tomato.rider.dto.RiderAvailabilityRequest;
import com.tomato.rider.dto.RiderStatusResponse;
import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;
import com.tomato.auth.entity.User;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class RiderService {

    private final RiderRepository riderRepository;

    public RiderService(RiderRepository riderRepository) {
        this.riderRepository = riderRepository;
    }

    @Transactional
    public RiderStatusResponse goOnline(User currentUser) {

        Rider rider = getRiderForUpdate(currentUser);

        rider.setOnline(true);
        rider.setLastHeartbeat(LocalDateTime.now());

        rider.setAvailable(
                rider.isAcceptingOrders()
                        && rider.getActiveCount() < rider.getCapacity()
        );

        return toResponse(rider);
    }

    @Transactional
    public RiderStatusResponse goOffline(User currentUser) {

        Rider rider = getRiderForUpdate(currentUser);

        rider.setOnline(false);
        rider.setAvailable(false);

        return toResponse(rider);
    }

    @Transactional
    public RiderStatusResponse updateAvailability(
            User currentUser,
            RiderAvailabilityRequest request
    ) {

        Rider rider = getRiderForUpdate(currentUser);

        if (!rider.isOnline()) {
            throw new ForbiddenOperationException(
                    "You must be online to change availability"
            );
        }

        if (request.available()
                && rider.getActiveCount() >= rider.getCapacity()) {

            throw new ForbiddenOperationException(
                    "You have reached your delivery capacity"
            );
        }

        rider.setAcceptingOrders(request.available());

        rider.setAvailable(
                rider.isOnline()
                        && rider.isAcceptingOrders()
                        && rider.getActiveCount() < rider.getCapacity()
        );

        return toResponse(rider);
    }

    private Rider getRiderForUpdate(User currentUser) {

        return riderRepository.findByUserIdForUpdate(
                currentUser.getId()
        ).orElseThrow(() ->
                new ResourceNotFoundException(
                        "Rider profile not found"
                )
        );
    }

    private RiderStatusResponse toResponse(Rider rider) {

        return new RiderStatusResponse(
                rider.getId(),
                rider.isOnline(),
                rider.isAvailable(),
                rider.getActiveCount(),
                rider.getCapacity()
        );
    }
}