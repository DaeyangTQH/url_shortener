package com.haichann.url_shortener.auth;

import com.haichann.url_shortener.notification.service.VerificationMailSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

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
        mvc.perform(post("/api/v1/auth/register/code").locale(vietnamese).contentType("application/json")
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("must not be blank"));
        mvc.perform(get("/api/v1/user/me").locale(vietnamese).header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid token."));
    }

    @Test
    void cannotSignInUntilEmailVerifiedAndCodeIsSingleUse() throws Exception {
        String username = UUID.randomUUID().toString();
        String email = username + "@example.com";
        var code = new AtomicReference<String>();
        doAnswer(call -> { code.set(call.getArgument(2)); return null; })
                .when(mail).send(eq(email), eq("VERIFY_REGISTRATION_EMAIL"), anyString());
        mvc.perform(post("/api/v1/auth/register").contentType("application/json").content("""
                {"username":"%s","email":"%s","password":"Long@Test99"}
                """.formatted(username, email))).andExpect(status().isAccepted());
        String login = "{\"email\":\"" + email + "\",\"password\":\"Long@Test99\"}";
        mvc.perform(post("/api/v1/auth/login").contentType("application/json").content(login))
                .andExpect(status().isForbidden());
        String verify = "{\"email\":\"" + email + "\",\"code\":\"%s\",\"password\":\"%s\"}";
        String wrong = "000000".equals(code.get()) ? "111111" : "000000";
        mvc.perform(post("/api/v1/auth/register/verify").contentType("application/json").content(verify.formatted(wrong, "Long@Test99")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/register/verify").contentType("application/json")
                        .content(verify.formatted(code.get(), "Wrong@Test99")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/register/verify").contentType("application/json")
                        .content(verify.formatted(code.get(), "Long@Test99")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/register/verify").contentType("application/json")
                        .content(verify.formatted(code.get(), "Long@Test99")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json").content(login))
                .andExpect(status().isOk()).andExpect(jsonPath("$.responseData.accessToken").isNotEmpty());
    }
}
