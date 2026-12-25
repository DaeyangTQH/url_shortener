package com.haichann.url_shortener.common.ratelimit;

import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RateLimitService {
    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>("""
            local current = tonumber(redis.call('GET', KEYS[1]) or '0')
            if current >= tonumber(ARGV[1]) then return 0 end
            if redis.call('INCR', KEYS[1]) == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[2])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    public boolean allow(RateLimitPolicy policy, String identifier) {
        if (policy == null || identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("Rate limit policy and identifier are required");
        }
        String key = "rate-limit:" + policy.getKeyPrefix() + ':' + identifier;
        try {
            return redis.execute(RATE_LIMIT_SCRIPT, List.of(key),
                    String.valueOf(policy.getLimit()), String.valueOf(policy.getWindow().toMillis())) == 1L;
        } catch (DataAccessResourceFailureException | QueryTimeoutException ex) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    public void requireAllowed(RateLimitPolicy policy, String identifier) {
        if (!allow(policy, identifier)) {
            throw new AppException(ErrorCode.RATE_LIMITED);
        }
    }
}
