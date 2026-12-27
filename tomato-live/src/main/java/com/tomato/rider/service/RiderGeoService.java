package com.tomato.rider.service;

import com.tomato.rider.dto.NearbyRiderResponse;
import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;

import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class RiderGeoService {

    private static final String RIDER_GEO_KEY = "riders:locations";

    private final StringRedisTemplate redisTemplate;
    private final RiderRepository riderRepository;

    public RiderGeoService(
            StringRedisTemplate redisTemplate,
            RiderRepository riderRepository
    ) {
        this.redisTemplate = redisTemplate;
        this.riderRepository = riderRepository;
    }

    @Transactional(readOnly = true)
    public List<NearbyRiderResponse> findNearbyAvailableRiders(
            double latitude,
            double longitude,
            double radiusInKm
    ) {

        validateCoordinates(latitude, longitude);

        if (radiusInKm <= 0 || radiusInKm > 20) {
            throw new IllegalArgumentException(
                    "Radius must be greater than 0 and at most 20 km"
            );
        }

        // Step 1: Search geographically in Redis.
        GeoResults<RedisGeoCommands.GeoLocation<String>> geoResults =
                redisTemplate.opsForGeo().search(
                        RIDER_GEO_KEY,
                        GeoReference.fromCoordinate(longitude, latitude),
                        new Distance(radiusInKm, Metrics.KILOMETERS),
                        RedisGeoCommands.GeoSearchCommandArgs
                                .newGeoSearchArgs()
                                .includeDistance()
                                .includeCoordinates()
                                .sortAscending()
                );

        if (geoResults == null || geoResults.getContent().isEmpty()) {
            return List.of();
        }

        // Step 2: Extract rider IDs from Redis.
        List<GeoResult<RedisGeoCommands.GeoLocation<String>>> results =
                geoResults.getContent();

        List<Long> riderIds = results.stream()
                .map(result -> Long.valueOf(
                        result.getContent().getName()
                ))
                .toList();

        // Step 3: Check actual rider availability in MySQL.
        if (riderIds.isEmpty()) {
            return List.of();
        }

        List<Rider> eligibleRiders =
                riderRepository.findEligibleRidersByIds(riderIds);

        Set<Long> eligibleIds = eligibleRiders.stream()
                .map(Rider::getId)
                .collect(java.util.stream.Collectors.toSet());

        // Step 4: Preserve Redis distance ordering.
        return results.stream()
                .filter(result -> eligibleIds.contains(
                        Long.valueOf(result.getContent().getName())
                ))
                .map(result -> {

                    var location = result.getContent();
                    var point = location.getPoint();

                    return new NearbyRiderResponse(
                            Long.valueOf(location.getName()),
                            result.getDistance().getValue(),
                            point.getY(),
                            point.getX()
                    );
                })
                .toList();
    }

    private void validateCoordinates(
            double latitude,
            double longitude
    ) {

        if (!Double.isFinite(latitude)
                || latitude < -90
                || latitude > 90) {

            throw new IllegalArgumentException(
                    "Invalid latitude"
            );
        }

        if (!Double.isFinite(longitude)
                || longitude < -180
                || longitude > 180) {

            throw new IllegalArgumentException(
                    "Invalid longitude"
            );
        }
    }
}