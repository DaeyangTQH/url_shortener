package com.haichann.url_shortener.auth.controller;

import com.haichann.url_shortener.auth.dto.PasswordResetCodeRequest;
import com.haichann.url_shortener.auth.dto.ResetPasswordRequest;
import com.haichann.url_shortener.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/password/reset")
@Tag(name = "Authentication")
@RequiredArgsConstructor
public class PasswordResetController {
    private final UserService userService;

    @PostMapping("/code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Request a password reset code")
    public void sendCode(@Valid @RequestBody PasswordResetCodeRequest request, HttpServletRequest servletRequest) {
        userService.requestPasswordReset(request.email(), servletRequest.getRemoteAddr());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Reset a password using an email verification code")
    public void reset(@Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(request);
    }
}
