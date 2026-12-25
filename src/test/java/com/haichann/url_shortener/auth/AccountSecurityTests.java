package com.haichann.url_shortener.auth;

import com.haichann.url_shortener.auth.security.JwtHelper;
import com.haichann.url_shortener.auth.verification.VerificationCodes;
import com.haichann.url_shortener.auth.verification.VerificationPurpose;
import com.haichann.url_shortener.common.ratelimit.RateLimitPolicy;
import com.haichann.url_shortener.common.ratelimit.RateLimitService;
import com.haichann.url_shortener.common.security.HmacService;
import com.haichann.url_shortener.config.JwtProperties;
import com.haichann.url_shortener.notification.service.VerificationMailSender;
import com.haichann.url_shortener.user.entity.User;
import com.haichann.url_shortener.user.entity.UserIdentity;
import com.haichann.url_shortener.user.enums.AuthProvider;
import com.haichann.url_shortener.user.enums.UserStatus;
import com.haichann.url_shortener.user.repository.RoleRepo;
import com.haichann.url_shortener.user.repository.UserIdentityRepo;
import com.haichann.url_shortener.user.repository.UserRepo;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AccountSecurityTests {
    private static final String AUTH = "/api/v1/auth";
    private static final String PROFILE = "/api/v1/user/me";
    private static final String OLD_PASSWORD = "Initial@123";
    private static final String NEW_PASSWORD = "Replacement@123";

    @Autowired MockMvc mvc;
    @Autowired UserRepo users;
    @Autowired UserIdentityRepo identities;
    @Autowired RoleRepo roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtHelper jwt;
    @Autowired JwtProperties jwtProperties;
    @Autowired VerificationCodes verificationCodes;
    @Autowired RateLimitService limits;
    @Autowired HmacService hmac;
    @MockitoBean VerificationMailSender mail;

    @Test
    void googleOnlyUserCanSetPasswordOnceUsingTheCorrectPurpose() throws Exception {
        User user = createUser(null);
        identities.save(UserIdentity.builder()
                .user(user)
                .provider(AuthProvider.GOOGLE)
                .providerUserId(UUID.randomUUID().toString())
                .providerEmail(user.getEmail())
                .isEmailVerified(true)
                .isPrimary(true)
                .build());
        String authorization = "Bearer " + jwt.generateToken(user);
        mvc.perform(get(PROFILE).header(AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseData.hasPassword").value(false))
                .andExpect(jsonPath("$.responseData.googleLinked").value(true));
        login(user.getEmail(), NEW_PASSWORD).andExpect(status().isUnauthorized());
        change(authorization, OLD_PASSWORD, NEW_PASSWORD).andExpect(status().isConflict());
        requestReset(user.getEmail()).andExpect(status().isAccepted()).andExpect(content().string(""));
        reset(user.getEmail(), "123456").andExpect(status().isBadRequest());

        var unrelatedCode = captureCode(user, VerificationPurpose.LINK_GOOGLE);
        verificationCodes.send(user, VerificationPurpose.LINK_GOOGLE);
        setup(authorization, unrelatedCode.get(5, TimeUnit.SECONDS)).andExpect(status().isBadRequest());
        var code = captureCode(user, VerificationPurpose.INITIAL_PASSWORD);
        mvc.perform(post(PROFILE + "/password/setup/code").header(AUTHORIZATION, authorization))
                .andExpect(status().isNoContent());
        String sentCode = code.get(5, TimeUnit.SECONDS);
        setup(authorization, wrongCode(sentCode)).andExpect(status().isBadRequest());
        login(user.getEmail(), NEW_PASSWORD).andExpect(status().isUnauthorized());
        setup(authorization, sentCode).andExpect(status().isNoContent());
        setup(authorization, sentCode).andExpect(status().isConflict());
        profile(authorization).andExpect(status().isOk());

        profile(loginSession(user.getEmail(), NEW_PASSWORD).authorization())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseData.id").value(user.getId().toString()))
                .andExpect(jsonPath("$.responseData.hasPassword").value(true))
                .andExpect(jsonPath("$.responseData.googleLinked").value(true))
                .andExpect(jsonPath("$.responseData.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.responseData.credentialsVersion").doesNotExist());
    }

    @Test
    void exhaustedProfileQuotasRejectCodeRequestsEvenWithoutCooldown() throws Exception {
        User google = createUser(null);
        identities.save(UserIdentity.builder().user(google).provider(AuthProvider.GOOGLE)
                .providerUserId(UUID.randomUUID().toString()).providerEmail(google.getEmail())
                .isEmailVerified(true).isPrimary(true).build());
        User local = createUser(OLD_PASSWORD);
        for (int i = 0; i < 5; i++) {
            limits.requireAllowed(RateLimitPolicy.SETUP_PASSWORD, google.getId().toString());
            limits.requireAllowed(RateLimitPolicy.LINK_GOOGLE, local.getId().toString());
        }
        mvc.perform(post(PROFILE + "/password/setup/code").header(AUTHORIZATION, "Bearer " + jwt.generateToken(google)))
                .andExpect(status().isTooManyRequests());
        mvc.perform(post(PROFILE + "/google/link/code").header(AUTHORIZATION, "Bearer " + jwt.generateToken(local)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void resetSharesQuotaAcrossEmailCaseAndKeepsTheSameResponseWhenExhausted() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String hash = hmac.hashEmail(email);
        for (int i = 0; i < 4; i++) {
            limits.requireAllowed(RateLimitPolicy.RESET_PASSWORD, hash);
        }
        requestReset(email.toUpperCase(Locale.ROOT)).andExpect(status().isAccepted());
        assertThat(limits.allow(RateLimitPolicy.RESET_PASSWORD, hash)).isFalse();
        requestReset(email).andExpect(status().isAccepted()).andExpect(content().string(""));
    }

    @Test
    void passwordChangeChecksCurrentPasswordAndUtf8LimitThenRevokesAllSessions() throws Exception {
        String email = createUser(OLD_PASSWORD).getEmail();
        var first = loginSession(email, OLD_PASSWORD);
        var second = loginSession(email, OLD_PASSWORD);
        String legacyAuthorization = legacyAuthorization(first);
        String maxLengthPassword = "Aa1!" + "é".repeat(34);

        change(first.authorization(), "Wrong@123", NEW_PASSWORD).andExpect(status().isBadRequest());
        change(first.authorization(), OLD_PASSWORD, maxLengthPassword + "é").andExpect(status().isBadRequest());
        login(email, OLD_PASSWORD).andExpect(status().isOk());
        login(email, NEW_PASSWORD).andExpect(status().isUnauthorized());
        profile(first.authorization()).andExpect(status().isOk());
        profile(second.authorization()).andExpect(status().isOk());
        profile(legacyAuthorization).andExpect(status().isOk());

        change(first.authorization(), OLD_PASSWORD, maxLengthPassword).andExpect(status().isOk());
        assertRevoked(first);
        assertRevoked(second);
        profile(legacyAuthorization).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("TOKEN_REVOKED"));
        login(email, OLD_PASSWORD).andExpect(status().isUnauthorized());
        profile(loginSession(email, maxLengthPassword).authorization()).andExpect(status().isOk());
    }

    @Test
    void passwordResetResponseIsGenericAndCodeIsSingleUseAndRevokesAllSessions() throws Exception {
        User user = createUser(OLD_PASSWORD);
        String email = user.getEmail();
        var first = loginSession(email, OLD_PASSWORD);
        var second = loginSession(email, OLD_PASSWORD);
        profile(first.authorization()).andExpect(status().isOk());
        profile(second.authorization()).andExpect(status().isOk());
        String missingEmail = UUID.randomUUID() + "@example.com";
        var code = captureCode(user, VerificationPurpose.RESET_PASSWORD);
        requestReset(missingEmail).andExpect(status().isAccepted()).andExpect(content().string(""));
        requestReset(email).andExpect(status().isAccepted()).andExpect(content().string(""));

        String sentCode = code.get(5, TimeUnit.SECONDS);
        String expectedError = reset(missingEmail, sentCode).andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        reset(email, wrongCode(sentCode)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(JsonPath.<String>read(expectedError, "$.message")));
        login(email, OLD_PASSWORD).andExpect(status().isOk());
        reset(email, sentCode).andExpect(status().isNoContent());
        reset(email, sentCode).andExpect(status().isBadRequest());
        login(email, OLD_PASSWORD).andExpect(status().isUnauthorized());
        assertRevoked(first);
        assertRevoked(second);
        profile(loginSession(email, NEW_PASSWORD).authorization()).andExpect(status().isOk());
    }

    private User createUser(String password) {
        String username = UUID.randomUUID().toString();
        return users.save(User.builder()
                .username(username)
                .email(username + "@example.com")
                .emailVerified(true)
                .avatarImageUrl("")
                .status(UserStatus.ACTIVE)
                .role(roles.findByRoleName("USER").orElseThrow())
                .passwordHash(password == null ? null : encoder.encode(password))
                .build());
    }

    private CompletableFuture<String> captureCode(User user, VerificationPurpose purpose) {
        var code = new CompletableFuture<String>();
        doAnswer(invocation -> {
            code.complete(invocation.getArgument(2));
            return null;
        }).when(mail).send(eq(user.getEmail()), eq(purpose.name()), anyString());
        return code;
    }

    private static String wrongCode(String code) {
        return "000000".equals(code) ? "111111" : "000000";
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post(AUTH + "/login").contentType(APPLICATION_JSON).content("""
                {"email":"%s","password":"%s"}
                """.formatted(email, password)));
    }

    private Session loginSession(String email, String password) throws Exception {
        String response = login(email, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Session(
                "Bearer " + JsonPath.<String>read(response, "$.responseData.accessToken"),
                JsonPath.read(response, "$.responseData.refreshToken"));
    }

    private ResultActions profile(String authorization) throws Exception {
        return mvc.perform(get(PROFILE).header(AUTHORIZATION, authorization));
    }

    private String legacyAuthorization(Session session) throws Exception {
        var token = JWSObject.parse(session.authorization().substring("Bearer ".length()));
        var claims = token.getPayload().toJSONObject();
        claims.remove("credentials_version");
        var legacy = new JWSObject(token.getHeader(), new Payload(claims));
        legacy.sign(new MACSigner(jwtProperties.getSecretKey().getBytes()));
        return "Bearer " + legacy.serialize();
    }

    private ResultActions setup(String authorization, String code) throws Exception {
        return mvc.perform(post(PROFILE + "/password/setup").header(AUTHORIZATION, authorization)
                .contentType(APPLICATION_JSON).content("""
                        {"code":"%s","newPassword":"%s"}
                        """.formatted(code, NEW_PASSWORD)));
    }

    private ResultActions change(String authorization, String current, String replacement) throws Exception {
        return mvc.perform(patch(PROFILE + "/password").header(AUTHORIZATION, authorization)
                .contentType(APPLICATION_JSON).content("""
                        {"currentPassword":"%s","newPassword":"%s"}
                        """.formatted(current, replacement)));
    }

    private ResultActions requestReset(String email) throws Exception {
        return mvc.perform(post(AUTH + "/password/reset/code").contentType(APPLICATION_JSON).content("""
                {"email":"%s"}
                """.formatted(email)));
    }

    private ResultActions reset(String email, String code) throws Exception {
        return mvc.perform(post(AUTH + "/password/reset").contentType(APPLICATION_JSON).content("""
                {"email":"%s","code":"%s","newPassword":"%s"}
                """.formatted(email, code, NEW_PASSWORD)));
    }

    private void assertRevoked(Session session) throws Exception {
        profile(session.authorization()).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("TOKEN_REVOKED"));
        mvc.perform(post(AUTH + "/refresh").contentType(APPLICATION_JSON).content("""
                {"refreshToken":"%s"}
                """.formatted(session.refreshToken()))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("REFRESH_TOKEN_REUSED"));
    }

    private record Session(String authorization, String refreshToken) {
    }
}
