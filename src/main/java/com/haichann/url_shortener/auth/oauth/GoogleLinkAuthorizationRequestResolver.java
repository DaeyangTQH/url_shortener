package com.haichann.url_shortener.auth.oauth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.stereotype.Component;

@Component
public class GoogleLinkAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {
    private final DefaultOAuth2AuthorizationRequestResolver delegate;
    private final GoogleLinkIntentRepository intents;

    public GoogleLinkAuthorizationRequestResolver(ClientRegistrationRepository registrations,
                                                  GoogleLinkIntentRepository intents) {
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations,
                OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
        this.intents = intents;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return applyLinkIntent(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        return applyLinkIntent(request, delegate.resolve(request, clientRegistrationId));
    }

    private OAuth2AuthorizationRequest applyLinkIntent(HttpServletRequest request,
                                                        OAuth2AuthorizationRequest authorizationRequest) {
        if (authorizationRequest == null || !"link".equals(request.getParameter("intent"))) {
            return authorizationRequest;
        }
        if (!"google".equals(authorizationRequest.getAttribute(OAuth2ParameterNames.REGISTRATION_ID))) {
            return null;
        }
        var intent = intents.consumePending(request);
        if (intent == null) {
            return null;
        }
        return OAuth2AuthorizationRequest.from(authorizationRequest)
                .additionalParameters(parameters -> parameters.put("prompt", "select_account"))
                .attributes(attributes -> attributes.put(GoogleLinkIntentRepository.LINK_INTENT, intent))
                .build();
    }
}
