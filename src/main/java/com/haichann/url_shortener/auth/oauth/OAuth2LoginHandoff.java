package com.haichann.url_shortener.auth.oauth;

import com.haichann.url_shortener.auth.dto.AuthenticationResponse;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class OAuth2LoginHandoff {
    private static final String PENDING_LOGIN = OAuth2LoginHandoff.class.getName();
    private final Clock clock;

    public OAuth2LoginHandoff() {
        this(Clock.systemUTC());
    }

    OAuth2LoginHandoff(Clock clock) {
        this.clock = clock;
    }

    void store(HttpServletRequest request, AuthenticationResponse tokens) {
        request.getSession().setAttribute(PENDING_LOGIN,
                new PendingLogin(new AtomicReference<>(tokens), clock.instant().plusSeconds(60)));
    }

    public AuthenticationResponse exchange(HttpServletRequest request) {
        var session = request.getSession(false);
        try {
            if (session != null && session.getAttribute(PENDING_LOGIN) instanceof PendingLogin pending) {
                var tokens = pending.tokens().getAndSet(null);
                if (tokens != null) {
                    session.invalidate();
                    if (clock.instant().isBefore(pending.expiresAt())) {
                        return tokens;
                    }
                }
            }
        } catch (IllegalStateException ignored) {
            // Another request can invalidate the session before this one reads it.
        }
        throw new AppException(ErrorCode.UNAUTHENTICATED, "error.oauth_exchange_unavailable");
    }

    private record PendingLogin(AtomicReference<AuthenticationResponse> tokens, Instant expiresAt) {
    }
}
