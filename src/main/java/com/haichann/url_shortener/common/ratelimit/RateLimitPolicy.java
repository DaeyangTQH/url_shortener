package com.haichann.url_shortener.common.ratelimit;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.Duration;

@Getter
@RequiredArgsConstructor
public enum RateLimitPolicy {
    REGISTER("register:email", 5, Duration.ofMinutes(15)),
    RESET_PASSWORD("reset-password:email", 5, Duration.ofMinutes(15)),
    SETUP_PASSWORD("setup-password:user", 5, Duration.ofMinutes(15)),
    LINK_GOOGLE("link-google:user", 5, Duration.ofMinutes(15));

    private final String keyPrefix;
    private final int limit;
    private final Duration window;
}
