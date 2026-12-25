package com.haichann.url_shortener.common.ratelimit;

import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.haichann.url_shortener.common.ratelimit.RateLimitPolicy.LINK_GOOGLE;
import static com.haichann.url_shortener.common.ratelimit.RateLimitPolicy.SETUP_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataRedisTest
@Import(RateLimitService.class)
class RateLimitServiceTests {
    @Autowired RateLimitService limits;
    @Autowired StringRedisTemplate redis;

    @Test
    void fixedWindowDoesNotSlideAndExpiresIndependentlyByUserAndAction() {
        String id = UUID.randomUUID().toString();
        String key = "rate-limit:setup-password:user:" + id;
        assertThat(limits.allow(SETUP_PASSWORD, id)).isTrue();
        assertThat(redis.getExpire(key)).isBetween(895L, 900L);
        redis.expire(key, Duration.ofSeconds(30));
        for (int i = 1; i < 5; i++) {
            assertThat(limits.allow(SETUP_PASSWORD, id)).isTrue();
        }
        assertThat(limits.allow(SETUP_PASSWORD, id)).isFalse();
        assertThat(redis.opsForValue().get(key)).isEqualTo("5");
        assertThat(redis.getExpire(key)).isBetween(1L, 30L);
        assertThat(limits.allow(LINK_GOOGLE, id)).isTrue();
        assertThat(limits.allow(SETUP_PASSWORD, UUID.randomUUID().toString())).isTrue();
        redis.expireAt(key, Instant.EPOCH);
        assertThat(limits.allow(SETUP_PASSWORD, id)).isTrue();
        assertThat(redis.opsForValue().get(key)).isEqualTo("1");
    }

    @Test
    void onlyFiveOfOneHundredConcurrentRequestsCanConsumeTheSameQuota() throws Exception {
        String id = UUID.randomUUID().toString();
        var start = new CyclicBarrier(100);
        var results = new ArrayList<Future<Boolean>>();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 100; i++) {
                results.add(pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return limits.allow(LINK_GOOGLE, id);
                }));
            }
            int accepted = 0;
            for (var result : results) {
                if (result.get(5, TimeUnit.SECONDS)) accepted++;
            }
            assertThat(accepted).isEqualTo(5);
        }
    }

    @Test
    void disconnectedRedisIsNotReportedAsExhaustedQuota() {
        var factory = mock(RedisConnectionFactory.class);
        when(factory.getConnection()).thenThrow(new RedisConnectionFailureException("Disconnected"));
        var unavailable = new RateLimitService(new StringRedisTemplate(factory));
        assertThatThrownBy(() -> unavailable.allow(LINK_GOOGLE, "123"))
                .isInstanceOfSatisfying(AppException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
    }
}
