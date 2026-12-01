package com.haichann.url_shortener.auth.oauth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;

@Component
public class GoogleLinkIntentRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final String PENDING_INTENT = GoogleLinkIntentRepository.class.getName() + ".PENDING";
    static final String LINK_INTENT = GoogleLinkIntentRepository.class.getName() + ".LINK";
    private static final Duration INTENT_LIFETIME = Duration.ofMinutes(5);

    private final HttpSessionOAuth2AuthorizationRequestRepository delegate =
            new HttpSessionOAuth2AuthorizationRequestRepository();

    public void savePending(HttpServletRequest request, Long userId) {
        HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            session.setAttribute(PENDING_INTENT, new LinkIntent(userId, Instant.now().plus(INTENT_LIFETIME)));
        }
    }

    LinkIntent consumePending(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            var intent = (LinkIntent) session.getAttribute(PENDING_INTENT);
            session.removeAttribute(PENDING_INTENT);
            return intent == null || intent.isExpired() ? null : intent;
        }
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return delegate.loadAuthorizationRequest(request);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeAuthorizationRequest(request, response);
            return;
        }
        synchronized (WebUtils.getSessionMutex(request.getSession())) {
            delegate.saveAuthorizationRequest(authorizationRequest, request, response);
        }
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                   HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            OAuth2AuthorizationRequest authorizationRequest = delegate.removeAuthorizationRequest(request, response);
            if (authorizationRequest != null && authorizationRequest.getAttribute(LINK_INTENT) instanceof LinkIntent intent) {
                // Carry the session request's metadata into this callback only after its state matched.
                request.setAttribute(LINK_INTENT, intent);
            }
            return authorizationRequest;
        }
    }

    LinkIntent takeCallbackIntent(HttpServletRequest request) {
        var intent = (LinkIntent) request.getAttribute(LINK_INTENT);
        request.removeAttribute(LINK_INTENT);
        return intent;
    }

    boolean consumeFailedCallback(HttpServletRequest request, HttpServletResponse response) {
        if (takeCallbackIntent(request) != null) {
            return true;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            // Spring can reject a malformed callback before it removes the authorization request.
            OAuth2AuthorizationRequest authorizationRequest = delegate.loadAuthorizationRequest(request);
            if (authorizationRequest == null || authorizationRequest.getAttribute(LINK_INTENT) == null) {
                return false;
            }
            delegate.removeAuthorizationRequest(request, response);
            return true;
        }
    }

    record LinkIntent(Long userId, Instant expiresAt) implements Serializable {
        boolean isExpired() {
            return !Instant.now().isBefore(expiresAt);
        }
    }
}
