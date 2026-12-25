package com.haichann.url_shortener.auth.oauth;

import com.haichann.url_shortener.auth.controller.AuthController;
import com.haichann.url_shortener.auth.mapper.AuthMapper;
import com.haichann.url_shortener.auth.repository.RefreshTokenRepo;
import com.haichann.url_shortener.auth.security.JwtHelper;
import com.haichann.url_shortener.auth.service.AuthenticationService;
import com.haichann.url_shortener.auth.service.impl.GoogleOAuth2ServiceImpl;
import com.haichann.url_shortener.auth.verification.VerificationCodes;
import com.haichann.url_shortener.auth.verification.VerificationPurpose;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.common.exception.GlobalExceptionHandler;
import com.haichann.url_shortener.common.ratelimit.RateLimitService;
import com.haichann.url_shortener.config.AppProperties;
import com.haichann.url_shortener.config.JwtProperties;
import com.haichann.url_shortener.user.entity.User;
import com.haichann.url_shortener.user.entity.UserIdentity;
import com.haichann.url_shortener.user.enums.AuthProvider;
import com.haichann.url_shortener.user.enums.UserStatus;
import com.haichann.url_shortener.user.repository.RoleRepo;
import com.haichann.url_shortener.user.repository.UserIdentityRepo;
import com.haichann.url_shortener.user.repository.UserRepo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.CACHE_CONTROL;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GoogleLinkTests {
    private static final String EMAIL = "local@example.com";
    private static final String SUBJECT = "google-user-123";
    private static final String PASSWORD = "LocalPass@123";
    private static final String CODE = "654321";
    private static final long USER_ID = 7L;
    private static final String FRONTEND = "http://localhost:5173";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final UserIdentityRepo identities = mock(UserIdentityRepo.class);
    private final UserRepo users = mock(UserRepo.class);
    private final RefreshTokenRepo refreshTokens = mock(RefreshTokenRepo.class);
    private final JwtHelper jwt = mock(JwtHelper.class);
    private final VerificationCodes codes = mock(VerificationCodes.class);
    private final AuthMapper mapper = Mappers.getMapper(AuthMapper.class);
    private final PasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final GoogleOAuth2ServiceImpl google = new GoogleOAuth2ServiceImpl(identities, users, mock(RoleRepo.class),
            refreshTokens, jwt, mapper, passwords, codes, mock(RateLimitService.class),
            new JwtProperties("unused", "test", 60, 15));
    private final GoogleLinkIntentRepository intents = new GoogleLinkIntentRepository();
    private final GoogleLinkAuthorizationRequestResolver resolver = new GoogleLinkAuthorizationRequestResolver(
            new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId("test-google-id").clientSecret("test-google-secret").build()), intents);
    private final AppProperties properties = new AppProperties("http://localhost:8080", new AppProperties.OAuth2(FRONTEND));
    private final OAuth2LoginHandoff handoff = new OAuth2LoginHandoff(Clock.fixed(NOW, ZoneOffset.UTC));
    private final OAuth2LoginSuccessHandler success = new OAuth2LoginSuccessHandler(
            new OAuth2ProviderRegistry(Map.of(AuthProvider.GOOGLE, google),
                    Map.of(AuthProvider.GOOGLE, new GoogleOAuth2ProfileExtractor(mapper))), google, intents, handoff, properties);
    private final OAuth2LoginFailureHandler failure = new OAuth2LoginFailureHandler(properties, intents);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AuthController(mock(AuthenticationService.class), handoff))
            .setControllerAdvice(new GlobalExceptionHandler(new StaticMessageSource())).build();

    private User local;

    @BeforeEach
    void setUp() {
        local = User.builder().status(UserStatus.ACTIVE).email(EMAIL).emailVerified(true)
                .passwordHash(passwords.encode(PASSWORD)).build();
        local.setId(USER_ID);
    }

    @Test
    void normalGoogleLoginDoesNotAutomaticallyLinkAnExistingEmail() throws Exception {
        when(users.existsByEmailIgnoreCase(EMAIL)).thenReturn(true);
        var response = new MockHttpServletResponse();
        success.onAuthenticationSuccess(new MockHttpServletRequest(), response, authentication(EMAIL, true));

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONTEND + "/oauth/callback?error=error.google_link_required");
        verify(identities, never()).save(any());
        verify(identities, never()).saveAndFlush(any());
        verifyNoInteractions(jwt, refreshTokens);
    }

    @Test
    void linkCodeAndStartRequireTheLinkPurposeAndCurrentPassword() {
        when(users.getUserByEmail(EMAIL)).thenReturn(Optional.of(local));
        when(users.lockByEmail(EMAIL)).thenReturn(Optional.of(local));
        google.sendLinkCode(EMAIL);
        verify(codes).send(local, VerificationPurpose.LINK_GOOGLE);

        assertThatThrownBy(() -> google.authorizeLink(EMAIL, CODE, "Incorrect@1"))
                .isInstanceOfSatisfying(AppException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
                    assertThat(error.getMessage()).isEqualTo("error.current_password_incorrect");
                });
        verify(codes, never()).verify(any(), any(), any());

        assertThat(google.authorizeLink(EMAIL, CODE, PASSWORD)).isEqualTo(USER_ID);
        verify(codes).verify(local, VerificationPurpose.LINK_GOOGLE, CODE);
    }

    @Test
    void verifiedMatchingCallbackLinksWithoutIssuingTokensAndLaterLoginUsesSameUser() throws Exception {
        when(users.lockByUserId(USER_ID)).thenReturn(Optional.of(local));
        var start = startRequest();
        var authorization = resolver.resolve(start);
        assertThat(authorization.getAuthorizationRequestUri()).contains("prompt=select_account");
        assertThat(resolver.resolve(start)).isNull();

        var response = complete(start, authorization, authentication("LOCAL@example.com", true));
        assertThat(response.getRedirectedUrl()).isEqualTo(FRONTEND + "/profile?googleLink=success");
        var persisted = ArgumentCaptor.forClass(UserIdentity.class);
        verify(identities).saveAndFlush(persisted.capture());
        assertThat(persisted.getValue().getUser().getId()).isEqualTo(USER_ID);
        assertThat(persisted.getValue().getProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(persisted.getValue().getProviderUserId()).isEqualTo(SUBJECT);
        assertThat(persisted.getValue().getProviderEmail()).isEqualTo("LOCAL@example.com");
        assertThat(persisted.getValue().getIsEmailVerified()).isTrue();
        assertThat(persisted.getValue().getIsPrimary()).isFalse();
        assertThat(local.getEmail()).isEqualTo(EMAIL);
        verifyNoInteractions(jwt, refreshTokens);

        when(identities.findUserIdByProviderAndProviderUserId(AuthProvider.GOOGLE, SUBJECT))
                .thenReturn(Optional.of(USER_ID));
        when(jwt.generateToken(local)).thenReturn("regular-access-token");
        when(jwt.generateRefreshToken()).thenReturn("regular-refresh-token");
        var request = new MockHttpServletRequest();
        var login = new MockHttpServletResponse();
        success.onAuthenticationSuccess(request, login, authentication(EMAIL, true));
        assertThat(login.getRedirectedUrl()).isEqualTo(FRONTEND + "/oauth/callback");
        verify(jwt).generateToken(local);

        var session = (MockHttpSession) request.getSession(false);
        mvc.perform(exchangeRequest()).andExpect(status().isUnauthorized());
        mvc.perform(exchangeRequest().session(new MockHttpSession())).andExpect(status().isUnauthorized());
        mvc.perform(exchangeRequest().session(session))
                .andExpect(status().isOk())
                .andExpect(header().string(CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.responseData.accessToken").value("regular-access-token"))
                .andExpect(jsonPath("$.responseData.refreshToken").value("regular-refresh-token"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(exchangeRequest().session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void oauthExchangeRejectsHandoffAtExpiration() throws Exception {
        var request = new MockHttpServletRequest();
        var issued = new OAuth2LoginHandoff(Clock.fixed(NOW.minusSeconds(60), ZoneOffset.UTC));
        issued.store(request, mapper.toAuthenticationResponse("access", "refresh"));
        mvc.perform(exchangeRequest().session((MockHttpSession) request.getSession(false)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.responseData").doesNotExist());
    }

    @Test
    void concurrentExchangesReturnTokensOnlyOnce() throws Exception {
        var request = new MockHttpServletRequest();
        handoff.store(request, mapper.toAuthenticationResponse("access", "refresh"));
        var session = (MockHttpSession) request.getSession(false);
        var start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> exchange = () -> {
                start.await(5, TimeUnit.SECONDS);
                return mvc.perform(exchangeRequest().session(session)).andReturn().getResponse().getStatus();
            };
            var first = executor.submit(exchange);
            var second = executor.submit(exchange);
            assertThat(List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 401);
        }
    }

    private static MockHttpServletRequestBuilder exchangeRequest() {
        return post("/api/v1/auth/oauth/exchange").contentType(APPLICATION_JSON).content("{}");
    }

    @Test
    void missingIntentDoesNotStartLinkOrAffectNormalGoogleLogin() {
        var request = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        request.setParameter("intent", "link");
        assertThat(resolver.resolve(request)).isNull();
        request.removeParameter("intent");
        assertThat(resolver.resolve(request).getAdditionalParameters()).doesNotContainKey("prompt");
    }

    @Test
    void wrongStateCannotConsumeLinkAndMatchingFailureCleansIt() throws Exception {
        var start = startRequest();
        var authorization = resolver.resolve(start);
        intents.saveAuthorizationRequest(authorization, start, new MockHttpServletResponse());

        var wrongState = callback(start, "wrong-state");
        var wrongResponse = new MockHttpServletResponse();
        assertThat(intents.removeAuthorizationRequest(wrongState, wrongResponse)).isNull();
        failure.onAuthenticationFailure(wrongState, wrongResponse, new BadCredentialsException("wrong state"));
        assertThat(wrongResponse.getRedirectedUrl()).isEqualTo(FRONTEND + "/oauth/callback?error=oauth_failed");

        var matchingState = callback(start, authorization.getState());
        var matchingResponse = new MockHttpServletResponse();
        failure.onAuthenticationFailure(matchingState, matchingResponse, new BadCredentialsException("malformed callback"));
        assertThat(matchingResponse.getRedirectedUrl()).isEqualTo(FRONTEND + "/profile?googleLink=failed");
        assertThat(intents.loadAuthorizationRequest(matchingState)).isNull();
        verifyNoInteractions(identities, jwt, refreshTokens);
    }

    @Test
    void expiredLinkCannotFallBackToLogin() throws Exception {
        var start = startRequest();
        var expiredAuthorization = OAuth2AuthorizationRequest.from(resolver.resolve(start))
                .attributes(attributes -> attributes.put(GoogleLinkIntentRepository.LINK_INTENT,
                        new GoogleLinkIntentRepository.LinkIntent(USER_ID, Instant.EPOCH)))
                .build();
        var response = complete(start, expiredAuthorization, authentication(EMAIL, true));

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONTEND + "/profile?googleLink=failed");
        verifyNoInteractions(identities, jwt, refreshTokens);
    }

    @Test
    void linkRejectsUnverifiedOrDifferentGoogleEmail() throws Exception {
        when(users.lockByUserId(USER_ID)).thenReturn(Optional.of(local));
        var start = startRequest();
        var wrongEmail = complete(start, resolver.resolve(start), authentication("other@example.com", true));
        assertThat(wrongEmail.getRedirectedUrl()).isEqualTo(FRONTEND + "/profile?googleLink=failed");
        var unverifiedStart = startRequest();
        var unverified = complete(unverifiedStart, resolver.resolve(unverifiedStart), authentication(EMAIL, false));
        assertThat(unverified.getRedirectedUrl()).isEqualTo(FRONTEND + "/profile?googleLink=failed");
        verify(identities, never()).saveAndFlush(any());
        verifyNoInteractions(jwt, refreshTokens);
    }

    @Test
    void linkReportsUniqueConstraintFailureWithoutIssuingTokens() throws Exception {
        when(users.lockByUserId(USER_ID)).thenReturn(Optional.of(local));
        when(identities.saveAndFlush(any(UserIdentity.class))).thenThrow(new DataIntegrityViolationException("duplicate"));
        var start = startRequest();
        var response = complete(start, resolver.resolve(start), authentication(EMAIL, true));

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONTEND + "/profile?googleLink=failed");
        verifyNoInteractions(jwt, refreshTokens);
    }

    private MockHttpServletResponse complete(MockHttpServletRequest start, OAuth2AuthorizationRequest authorization,
                                             OAuth2AuthenticationToken authentication) throws Exception {
        intents.saveAuthorizationRequest(authorization, start, new MockHttpServletResponse());
        var callback = callback(start, authorization.getState());
        var response = new MockHttpServletResponse();
        assertThat(intents.removeAuthorizationRequest(callback, response)).isSameAs(authorization);
        success.onAuthenticationSuccess(callback, response, authentication);
        assertThat(intents.loadAuthorizationRequest(callback)).isNull();
        return response;
    }

    private MockHttpServletRequest startRequest() {
        var request = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        request.setParameter("intent", "link");
        intents.savePending(request, USER_ID);
        return request;
    }

    private MockHttpServletRequest callback(MockHttpServletRequest start, String state) {
        var request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.setSession(start.getSession());
        request.setParameter("state", state);
        return request;
    }

    private OAuth2AuthenticationToken authentication(String email, boolean verified) {
        var authorities = List.of(new SimpleGrantedAuthority("OIDC_USER"));
        var principal = new DefaultOAuth2User(authorities,
                Map.of("sub", SUBJECT, "email", email, "email_verified", verified), "sub");
        return new OAuth2AuthenticationToken(principal, authorities, "google");
    }
}
