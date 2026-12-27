package com.tomato.rider.service;

import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class RiderOfflineScheduler {

    private static final String RIDER_GEO_KEY = "riders:locations";

    private static final int HEARTBEAT_TIMEOUT_SECONDS = 60;

    private final RiderRepository riderRepository;
    private final StringRedisTemplate redisTemplate;

    public RiderOfflineScheduler(
            RiderRepository riderRepository,
            StringRedisTemplate redisTemplate
    ) {
        this.riderRepository = riderRepository;
        this.redisTemplate = redisTemplate;
    }

    @Scheduled(fixedDelay = 15000)
    @Transactional
    public void markStaleRidersOffline() {

        LocalDateTime cutoff = LocalDateTime.now()
                .minusSeconds(HEARTBEAT_TIMEOUT_SECONDS);

        List<Rider> staleRiders =
                riderRepository.findStaleOnlineRidersForUpdate(cutoff);

        if (staleRiders.isEmpty()) {
            return;
        }

        for (Rider rider : staleRiders) {

            // Mark the rider offline in MySQL.
            rider.setOnline(false);
            rider.setAvailable(false);

            // Remove the stale geographic location from Redis.
            redisTemplate.opsForGeo().remove(
                    RIDER_GEO_KEY,
                    rider.getId().toString()
            );
        }
    }
}