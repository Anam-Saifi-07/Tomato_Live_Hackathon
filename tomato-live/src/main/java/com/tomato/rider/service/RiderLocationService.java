package com.tomato.rider.service;

import com.tomato.auth.entity.User;
import com.tomato.comman.exception.ForbiddenOperationException;
import com.tomato.comman.exception.ResourceNotFoundException;
import com.tomato.rider.dto.LocationUpdateRequest;
import com.tomato.rider.dto.LocationUpdateResponse;
import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;

import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class RiderLocationService {

    private static final String RIDER_GEO_KEY = "riders:locations";

    private final RiderRepository riderRepository;
    private final StringRedisTemplate redisTemplate;

    public RiderLocationService(
            RiderRepository riderRepository,
            StringRedisTemplate redisTemplate
    ) {
        this.riderRepository = riderRepository;
        this.redisTemplate = redisTemplate;
    }

    @Transactional
    public LocationUpdateResponse updateLocation(
            User currentUser,
            LocationUpdateRequest request
    ) {

        Rider rider = riderRepository.findByUserIdForUpdate(
                currentUser.getId()
        ).orElseThrow(() ->
                new ResourceNotFoundException("Rider profile not found")
        );

        if (!Boolean.TRUE.equals(rider.isOnline())) {
            throw new ForbiddenOperationException(
                    "You must be online to update your location"
            );
        }

        LocalDateTime now = LocalDateTime.now();

        // Store the latest geographic location in Redis.
        redisTemplate.opsForGeo().add(
                RIDER_GEO_KEY,
                new Point(request.longitude(), request.latitude()),
                rider.getId().toString()
        );

        // Update the persistent rider record in MySQL.
        rider.setLastLatitude(
                java.math.BigDecimal.valueOf(request.latitude())
        );

        rider.setLastLongitude(
                java.math.BigDecimal.valueOf(request.longitude())
        );

        rider.setLastLocationUpdate(now);
        rider.setLastHeartbeat(now);

        return new LocationUpdateResponse(
                rider.getId(),
                request.latitude(),
                request.longitude(),
                now
        );
    }
}