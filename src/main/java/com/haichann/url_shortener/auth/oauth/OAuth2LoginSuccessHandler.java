package com.haichann.url_shortener.auth.oauth;

import com.haichann.url_shortener.auth.service.impl.GoogleOAuth2ServiceImpl;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.auth.dto.AuthenticationResponse;
import com.haichann.url_shortener.config.AppProperties;
import com.haichann.url_shortener.user.enums.AuthProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Slf4j
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    static final String CALLBACK_PATH = "/oauth/callback";

    OAuth2ProviderRegistry oauth2ProviderRegistry;
    GoogleOAuth2ServiceImpl googleOAuth2Service;
    GoogleLinkIntentRepository googleLinkIntentRepository;

    AppProperties appProperties;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        var linkIntent = googleLinkIntentRepository.takeCallbackIntent(request);
        if (linkIntent != null) {
            completeGoogleLink(response, authentication, linkIntent);
            return;
        }

        try {
            OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
            AuthProvider provider =
                    oauth2ProviderRegistry.resolveProvider(token.getAuthorizedClientRegistrationId());

            OAuthUserProfile profile =
                    oauth2ProviderRegistry.getExtractor(provider).extract(token.getPrincipal());
            AuthenticationResponse authResponse =
                    oauth2ProviderRegistry.getService(provider).processLogin(profile);

            // The OAuth handshake session is no longer needed once the JWT is issued
            invalidateSession(request);

            String redirectUrl = UriComponentsBuilder
                    .fromUriString(appProperties.getOauth2().frontendRedirectUrl() + CALLBACK_PATH)
                    .queryParam("accessToken", authResponse.getAccessToken())
                    .queryParam("refreshToken", authResponse.getRefreshToken())
                    .build()
                    .toUriString();

            response.sendRedirect(redirectUrl);
        } catch (AppException exception) {
            redirectWithError(request, response, exception.getMessage());
        } catch (Exception exception) {
            redirectWithError(request, response, "oauth_failed");
        }
    }

    private void completeGoogleLink(HttpServletResponse response, Authentication authentication,
                                    GoogleLinkIntentRepository.LinkIntent intent) throws IOException {
        boolean linked = false;
        try {
            OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
            if (!intent.isExpired() && oauth2ProviderRegistry.resolveProvider(
                    token.getAuthorizedClientRegistrationId()) == AuthProvider.GOOGLE) {
                OAuthUserProfile profile = oauth2ProviderRegistry.getExtractor(AuthProvider.GOOGLE)
                        .extract(token.getPrincipal());
                googleOAuth2Service.linkGoogle(intent.userId(), profile);
                linked = true;
            }
        } catch (AppException ignored) {
            // Do not disclose email or identity conflicts to the browser.
        } catch (RuntimeException exception) {
            log.warn("Google account linking failed unexpectedly ({})", exception.getClass().getSimpleName());
        }
        redirectGoogleLinkResult(appProperties, response, linked);
    }

    static void redirectGoogleLinkResult(AppProperties appProperties, HttpServletResponse response,
                                         boolean linked) throws IOException {
        String redirectUrl = UriComponentsBuilder
                .fromUriString(appProperties.getOauth2().frontendRedirectUrl() + "/profile")
                .queryParam("googleLink", linked ? "success" : "failed")
                .build()
                .toUriString();
        response.sendRedirect(redirectUrl);
    }

    private void redirectWithError(HttpServletRequest request,
                                   HttpServletResponse response,
                                   String error) throws IOException {
        invalidateSession(request);

        String redirectUrl = UriComponentsBuilder
                .fromUriString(appProperties.getOauth2().frontendRedirectUrl() + CALLBACK_PATH)
                .queryParam("error", error)
                .build()
                .toUriString();

        response.sendRedirect(redirectUrl);
    }

    private void invalidateSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
