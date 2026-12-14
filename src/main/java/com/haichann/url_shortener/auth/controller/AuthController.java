package com.haichann.url_shortener.auth.controller;

import com.haichann.url_shortener.common.base.ApiResponse;
import com.haichann.url_shortener.auth.dto.LocalRegisterRequest;
import com.haichann.url_shortener.auth.dto.RegistrationEmailRequest;
import com.haichann.url_shortener.auth.dto.RegistrationVerificationRequest;
import com.haichann.url_shortener.auth.dto.LogoutRequest;
import com.haichann.url_shortener.auth.dto.RefreshTokenRequest;
import com.haichann.url_shortener.auth.dto.AuthenticationResponse;
import com.haichann.url_shortener.auth.oauth.OAuth2LoginHandoff;
import com.haichann.url_shortener.auth.service.AuthenticationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.haichann.url_shortener.auth.dto.LocalLoginRequest;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;


@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Local authentication endpoints for issuing JWT access tokens.")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@RequiredArgsConstructor
public class AuthController {

    AuthenticationService authenticationService;
    OAuth2LoginHandoff loginHandoff;

    @PostMapping(path = "/oauth/exchange", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Exchange a completed OAuth browser session for tokens once")
    public ResponseEntity<ApiResponse<AuthenticationResponse>> exchangeOAuthLogin(HttpServletRequest request) {
        var tokens = loginHandoff.exchange(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.<AuthenticationResponse>builder().responseData(tokens).build());
    }

    @PostMapping("/login")
    @Operation(
            summary = "Login with email and password",
            description = "Authenticates a local user and returns a JWT access token."
    )
    public ApiResponse<AuthenticationResponse> login(@Valid @RequestBody LocalLoginRequest loginRequest) {
        var result = authenticationService.login(loginRequest);
        return ApiResponse.<AuthenticationResponse>builder()
                .responseData(result)
                .build();
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Register a local account pending email verification")
    public void register(@Valid @RequestBody LocalRegisterRequest request) {
        String email = authenticationService.register(request);
        authenticationService.resendRegistrationCode(email);
    }

    @PostMapping("/register/code")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendRegistrationCode(@Valid @RequestBody RegistrationEmailRequest request) {
        authenticationService.resendRegistrationCode(request.email());
    }

    @PostMapping("/register/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyRegistration(@Valid @RequestBody RegistrationVerificationRequest request) {
        authenticationService.verifyRegistration(request.email(), request.code(), request.password());
    }

    @PostMapping("/refresh")
    @Operation(
            summary = "Refresh access token",
            description = "Refreshes the JWT access token using a valid refresh token."
    )
    public ApiResponse<AuthenticationResponse> refreshToken(@Valid @RequestBody RefreshTokenRequest refreshToken) {
        var result = authenticationService.refreshToken(refreshToken);
        return ApiResponse.<AuthenticationResponse>builder()
                .responseData(result)
                .build();
    }

    @PostMapping("/logout")
    @Operation(
            summary = "Logout and invalidate refresh token",
            description = "Logs out the user and invalidates the provided refresh token."
    )
    public ApiResponse<Void> logout(
            @RequestHeader("Authorization") String authorizationHeader,
            @Valid @RequestBody LogoutRequest request
    ) {
        authenticationService.logout(authorizationHeader, request);
        return ApiResponse.<Void>builder().build();
    }
}
