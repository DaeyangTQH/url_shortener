package com.haichann.url_shortener.auth.service;

import com.haichann.url_shortener.auth.dto.LocalLoginRequest;
import com.haichann.url_shortener.auth.dto.LocalRegisterRequest;
import com.haichann.url_shortener.auth.dto.LogoutRequest;
import com.haichann.url_shortener.auth.dto.RefreshTokenRequest;
import com.haichann.url_shortener.auth.dto.AuthenticationResponse;

public interface AuthenticationService {
    AuthenticationResponse login(LocalLoginRequest request);
    String register(LocalRegisterRequest request);
    void resendRegistrationCode(String email);
    void verifyRegistration(String email, String code, String password);
    AuthenticationResponse refreshToken(RefreshTokenRequest refreshToken);
    void logout(String authorizationHeader, LogoutRequest request);

}
