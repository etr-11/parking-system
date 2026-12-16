package ru.mirea.parking.integration;

import java.time.Duration;
import java.util.*;
import java.util.function.Supplier;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class SpaceLock {
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);
    private final StringRedisTemplate redis;

    public SpaceLock(StringRedisTemplate redis) { this.redis = redis; }

    public <T> T execute(UUID spaceId, Supplier<T> action) {
        String key = "booking:space:" + spaceId;
        String token = UUID.randomUUID().toString();
        try {
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, Duration.ofSeconds(10)))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Space is being booked concurrently");
            }
        } catch (DataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Booking lock unavailable", ex);
        }
        try {
            return action.get();
        } finally {
            try {
                redis.execute(RELEASE, List.of(key), token);
            } catch (DataAccessException ex) {
                LoggerFactory.getLogger(SpaceLock.class).warn("Lock release failed for {}; TTL will release it", spaceId, ex);
            }
        }
    }
}
