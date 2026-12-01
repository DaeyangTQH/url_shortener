package com.haichann.url_shortener.user.controller;

import com.haichann.url_shortener.auth.oauth.GoogleLinkIntentRepository;
import com.haichann.url_shortener.auth.service.impl.GoogleOAuth2ServiceImpl;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.config.OpenApiConfig;
import com.haichann.url_shortener.user.dto.GoogleLinkStartRequest;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "User Profile")
public class GoogleLinkController {
    private static final String LINK_PATH = "/api/v1/user/me/google/link";

    private final GoogleOAuth2ServiceImpl googleOAuth2Service;
    private final GoogleLinkIntentRepository intents;

    @PostMapping(LINK_PATH + "/code")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    public void sendCode(Authentication authentication) {
        googleOAuth2Service.sendLinkCode(authentication.getName());
    }

    @PostMapping(LINK_PATH + "/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    public void start(Authentication authentication, @Valid @RequestBody GoogleLinkStartRequest body,
                      HttpServletRequest request) {
        Long userId = googleOAuth2Service.authorizeLink(authentication.getName(), body.code(), body.currentPassword());
        intents.savePending(request, userId);
    }

    @GetMapping(path = "/oauth2/authorization/google", params = "intent=link")
    public void rejectMissingLinkIntent() {
        // A valid link request is redirected by Spring Security before it reaches MVC.
        throw new AppException(ErrorCode.INVALID_REQUEST, "error.google_link_intent_invalid");
    }
}
