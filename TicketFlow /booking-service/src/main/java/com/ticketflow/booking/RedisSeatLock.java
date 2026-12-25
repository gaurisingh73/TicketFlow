package com.ticketflow.booking;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataAccessException;

@Component
public class RedisSeatLock {
    private static final Logger log = LoggerFactory.getLogger(RedisSeatLock.class);
    private final StringRedisTemplate redis;
    private final boolean enabled;
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
        "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end", Long.class);
    public RedisSeatLock(StringRedisTemplate redis, @Value("${ticketflow.redis-enabled:true}") boolean enabled) {
        this.redis = redis; this.enabled = enabled;
    }

    /** Short request mutex, distinct from the durable database reservation deadline.
     * PostgreSQL remains authoritative even on Redis timeout/failure or stale lock ownership. */
    public <T> T withLock(long seatId, Supplier<T> operation) {
        if (!enabled) return operation.get();
        String key = "ticketflow:seat:mutex:" + seatId;
        String owner = UUID.randomUUID().toString();
        boolean acquired;
        try { acquired = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, Duration.ofSeconds(15))); }
        catch (DataAccessException e) {
            log.warn("Redis unavailable; using PostgreSQL seat guard");
            return operation.get();
        }
        if (!acquired) throw new ResponseStatusException(HttpStatus.CONFLICT, "Seat is being reserved; retry with the same idempotency key");
        try { return operation.get(); }
        finally {
            try { redis.execute(RELEASE, List.of(key), owner); }
            catch (DataAccessException e) { log.warn("Redis mutex release deferred to TTL"); }
        }
    }
}
