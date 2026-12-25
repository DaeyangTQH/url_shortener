package com.haichann.url_shortener.auth;

import com.haichann.url_shortener.auth.oauth.OAuthUserProfile;
import com.haichann.url_shortener.auth.service.OAuth2Service;
import com.haichann.url_shortener.config.JwtProperties;
import com.haichann.url_shortener.notification.service.VerificationMailSender;
import com.haichann.url_shortener.user.enums.AuthProvider;
import com.haichann.url_shortener.user.enums.UserStatus;
import com.haichann.url_shortener.user.repository.UserRepo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RegistrationVerificationTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepo users;
    @Autowired OAuth2Service google;
    @Autowired StringRedisTemplate redis;
    @Autowired JwtProperties jwtProperties;
    @MockitoBean VerificationMailSender mail;

    @Test
    void errorMessagesRemainEnglishForVietnameseRequests() throws Exception {
        Locale vietnamese = Locale.forLanguageTag("vi");
        mvc.perform(post("/api/v1/auth/login").locale(vietnamese).contentType("application/json")
                        .content("""
                                {"email":"nobody-%s@example.com","password":"Long@Test99"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));
        mvc.perform(post("/api/v1/auth/register").locale(vietnamese).contentType("application/json")
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please do not leave this field blank."));
        mvc.perform(get("/api/v1/user/me").locale(vietnamese).header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid token."));
    }

    @Test
    void onlyVerifiedEmailCreatesAnAccountWithTheChosenPassword() throws Exception {
        String username = UUID.randomUUID().toString();
        String email = username + "@example.com";
        var code = captureCode(email);
        requestCode(email).andExpect(status().isAccepted());
        assertThat(users.getUserByEmail(email)).isEmpty();
        login(email, "Long@Test99").andExpect(status().isUnauthorized());

        String wrong = "000000".equals(code.get()) ? "111111" : "000000";
        verify(email, wrong, username, "Long@Test99").andExpect(status().isBadRequest());
        verify(email, code.get(), username, "weak").andExpect(status().isBadRequest());
        assertThat(users.getUserByEmail(email)).isEmpty();

        verify(email, code.get(), username, "Long@Test99").andExpect(status().isNoContent());
        var user = users.getUserByEmail(email).orElseThrow();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getEmailVerified()).isTrue();
        assertThat(redis.hasKey(challengeKey(email))).isFalse();
        verify(email, code.get(), "changed-" + username, "Wrong@Test99").andExpect(status().isConflict());
        requestCode(email.toUpperCase(Locale.ROOT)).andExpect(status().isConflict());
        login(email, "Wrong@Test99").andExpect(status().isUnauthorized());
        login(email, "Long@Test99").andExpect(status().isOk())
                .andExpect(jsonPath("$.responseData.accessToken").isNotEmpty());
    }

    @Test
    void registrationQuotaSurvivesCooldownAndEmailCaseChanges() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        requestCode(email).andExpect(status().isAccepted());
        for (int i = 1; i < 5; i++) {
            requestCode(email).andExpect(status().isTooManyRequests());
        }
        redis.expireAt(challengeKey(email) + ":cooldown", Instant.EPOCH);
        requestCode(email.toUpperCase(Locale.ROOT)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("RATE_LIMITED"));
        requestCode(UUID.randomUUID() + "@example.com").andExpect(status().isAccepted());
    }

    @Test
    void expiredSignupCanRestartWithoutReservingTheEmail() throws Exception {
        String username = UUID.randomUUID().toString();
        String email = username + "@example.com";
        var code = captureCode(email);
        requestCode(email).andExpect(status().isAccepted());
        requestCode(email.toUpperCase(Locale.ROOT)).andExpect(status().isTooManyRequests());

        String key = challengeKey(email);
        assertThat(redis.expireAt(key, Instant.EPOCH)).isTrue();
        assertThat(redis.expireAt(key + ":cooldown", Instant.EPOCH)).isTrue();
        verify(email, code.get(), username, "Old@Test99").andExpect(status().isBadRequest());
        assertThat(users.getUserByEmail(email)).isEmpty();

        requestCode(email).andExpect(status().isAccepted());
        verify(email, code.get(), username, "New@Test99").andExpect(status().isNoContent());
        login(email, "Old@Test99").andExpect(status().isUnauthorized());
        login(email, "New@Test99").andExpect(status().isOk());
    }

    @Test
    void concurrentConfirmationCanCreateOnlyOneAccountForTheEmail() throws Exception {
        String username = UUID.randomUUID().toString();
        String email = username + "@example.com";
        var code = captureCode(email);
        requestCode(email).andExpect(status().isAccepted());

        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return verify(email, code.get(), username, "First@Test99").andReturn().getResponse().getStatus();
            });
            var second = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return verify(email.toUpperCase(Locale.ROOT), code.get(), "other-" + username, "Other@Test99")
                        .andReturn().getResponse().getStatus();
            });
            int a = first.get(8, TimeUnit.SECONDS);
            int b = second.get(8, TimeUnit.SECONDS);
            assertThat(Math.min(a, b)).isEqualTo(204);
            assertThat(Math.max(a, b)).isIn(400, 409);
            assertThat(users.getUserByEmail(a == 204 ? email.toUpperCase(Locale.ROOT) : email)).isEmpty();
        }
    }

    @Test
    void unverifiedSignupDoesNotBlockGoogle() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        var code = captureCode(email);
        requestCode(email).andExpect(status().isAccepted());

        var profile = OAuthUserProfile.builder().provider(AuthProvider.GOOGLE)
                .providerUserId(UUID.randomUUID().toString()).email(email).emailVerified(true).build();
        assertThat(google.processLogin(profile).getAccessToken()).isNotBlank();
        verify(email, code.get(), UUID.randomUUID().toString(), "Local@Test99").andExpect(status().isConflict());
        assertThat(users.getUserByEmail(email).orElseThrow().getPasswordHash()).isNull();
    }

    private AtomicReference<String> captureCode(String email) {
        var code = new AtomicReference<String>();
        doAnswer(call -> { code.set(call.getArgument(2)); return null; })
                .when(mail).send(eq(email), eq("VERIFY_REGISTRATION_EMAIL"), anyString());
        return code;
    }

    private ResultActions requestCode(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType("application/json")
                .content("{\"email\":\"%s\"}".formatted(email)));
    }

    private ResultActions verify(String email, String code, String username, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/register/verify").contentType("application/json").content("""
                {"email":"%s","code":"%s","username":"%s","password":"%s"}
                """.formatted(email, code, username, password)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private String challengeKey(String email) throws Exception {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(jwtProperties.getSecretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "account-verification:VERIFY_REGISTRATION_EMAIL:"
                + HexFormat.of().formatHex(mac.doFinal(email.getBytes(StandardCharsets.UTF_8)));
    }
}
