package com.haichann.url_shortener.auth.service.impl;

import com.haichann.url_shortener.auth.oauth.OAuthUserProfile;
import com.haichann.url_shortener.auth.service.OAuth2Service;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.common.ratelimit.RateLimitPolicy;
import com.haichann.url_shortener.common.ratelimit.RateLimitService;
import com.haichann.url_shortener.auth.security.JwtHelper;
import com.haichann.url_shortener.auth.dto.AuthenticationResponse;
import com.haichann.url_shortener.auth.mapper.AuthMapper;
import com.haichann.url_shortener.auth.verification.VerificationCodes;
import com.haichann.url_shortener.auth.verification.VerificationPurpose;
import com.haichann.url_shortener.config.JwtProperties;
import com.haichann.url_shortener.user.entity.User;
import com.haichann.url_shortener.user.enums.AuthProvider;
import com.haichann.url_shortener.user.enums.UserStatus;
import com.haichann.url_shortener.auth.repository.RefreshTokenRepo;
import com.haichann.url_shortener.user.repository.RoleRepo;
import com.haichann.url_shortener.user.repository.UserIdentityRepo;
import com.haichann.url_shortener.user.repository.UserRepo;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class GoogleOAuth2ServiceImpl implements OAuth2Service {

    UserIdentityRepo userIdentityRepo;
    UserRepo userRepo;
    RoleRepo roleRepo;
    RefreshTokenRepo refreshTokenRepo;
    JwtHelper jwtHelper;
    AuthMapper authMapper;
    PasswordEncoder passwordEncoder;
    VerificationCodes verificationCodes;
    RateLimitService rateLimitService;

    JwtProperties jwtProperties;

    @Override
    public AuthProvider getAuthProvider() {
        return AuthProvider.GOOGLE;
    }

    @Transactional
    @Override
    public AuthenticationResponse processLogin(OAuthUserProfile profile) {
        validateProfile(profile);

        Optional<Long> existingUserId = userIdentityRepo.findUserIdByProviderAndProviderUserId(
                AuthProvider.GOOGLE, profile.getProviderUserId());

        User user;
        if (existingUserId.isPresent()) {
            user = userRepo.lockByUserId(existingUserId.get())
                    .orElseThrow(() -> new AppException(ErrorCode.PERMISSION_DENIED));
        } else {
            if (userRepo.existsByEmailIgnoreCase(profile.getEmail())) {
                throw new AppException(ErrorCode.CONFLICT, "error.google_link_required");
            }
            user = createOAuthUser(profile);
            userIdentityRepo.save(authMapper.toUserIdentity(user, profile, LocalDateTime.now(), true));
        }

        if (!UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new AppException(ErrorCode.PERMISSION_DENIED);
        }

        user.setLastLoginAt(LocalDateTime.now());
        if (user.getEmail().equalsIgnoreCase(profile.getEmail())) {
            user.setEmailVerified(true);
        }
        if (StringUtils.hasText(profile.getAvatarUrl())) {
            user.setAvatarImageUrl(profile.getAvatarUrl());
        }
        userRepo.save(user);

        String accessToken = jwtHelper.generateToken(user);
        String refreshToken = jwtHelper.generateRefreshToken();
        setRefreshToken(refreshToken, user);

        return authMapper.toAuthenticationResponse(accessToken, refreshToken);
    }

    public void sendLinkCode(String email) {
        User user = userRepo.getUserByEmail(email).orElseThrow(GoogleOAuth2ServiceImpl::linkUnavailable);
        requireLinkable(user);
        rateLimitService.requireAllowed(RateLimitPolicy.LINK_GOOGLE, user.getId().toString());
        verificationCodes.send(user, VerificationPurpose.LINK_GOOGLE);
    }

    @Transactional
    public Long authorizeLink(String email, String code, String currentPassword) {
        User user = userRepo.lockByEmail(email).orElseThrow(GoogleOAuth2ServiceImpl::linkUnavailable);
        requireLinkable(user);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "error.current_password_incorrect");
        }
        verificationCodes.verify(user, VerificationPurpose.LINK_GOOGLE, code);
        return user.getId();
    }

    @Transactional
    public void linkGoogle(Long userId, OAuthUserProfile profile) {
        validateProfile(profile);
        User user = userRepo.lockByUserId(userId).orElseThrow(GoogleOAuth2ServiceImpl::linkUnavailable);
        requireLinkable(user);
        if (!user.getEmail().equalsIgnoreCase(profile.getEmail())
                || userIdentityRepo.findUserIdByProviderAndProviderUserId(
                        AuthProvider.GOOGLE, profile.getProviderUserId()).isPresent()) {
            throw linkUnavailable();
        }
        try {
            userIdentityRepo.saveAndFlush(authMapper.toUserIdentity(user, profile, LocalDateTime.now(), false));
        } catch (DataIntegrityViolationException exception) {
            // A different account may have linked the same Google subject after our lookup.
            throw linkUnavailable();
        }
    }

    // Validate that the OAuth profile contains all required information
    private void validateProfile(OAuthUserProfile profile) {
        if (profile.getProvider() != AuthProvider.GOOGLE
                || !StringUtils.hasText(profile.getProviderUserId())
                || !StringUtils.hasText(profile.getEmail())
                || !profile.isEmailVerified()) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "error.oauth_profile_invalid");
        }
    }

    private void requireLinkable(User user) {
        if (user.getStatus() != UserStatus.ACTIVE || user.getPasswordHash() == null
                || userIdentityRepo.existsByUserIdAndProvider(user.getId(), AuthProvider.GOOGLE)) {
            throw linkUnavailable();
        }
    }

    private static AppException linkUnavailable() {
        return new AppException(ErrorCode.CONFLICT, "error.google_link_unavailable");
    }

    private User createOAuthUser(OAuthUserProfile profile) {
        var userRole = roleRepo.findByRoleName("USER")
                .orElseThrow(() -> new AppException(ErrorCode.INTERNAL_ERROR, "error.default_user_role_missing"));

        User user = authMapper.toOAuthUser(profile, userRole, generateUsername(profile.getEmail()));

        return userRepo.save(user);
    }

    private String generateUsername(String email) {
        String localPart = email.substring(0, email.indexOf('@'));
        String base = localPart.replaceAll("[^a-zA-Z0-9._-]", "");
        if (!StringUtils.hasText(base)) {
            base = "user";
        }

        String candidate = base;
        int suffix = 1;
        while (userRepo.existsByUsername(candidate)) {
            candidate = base + "_" + suffix;
            suffix++;
        }
        return candidate;
    }

    private void setRefreshToken(String refreshToken, User user) {
        refreshTokenRepo.save(authMapper.toRefreshToken(
                hashToken(refreshToken), user, LocalDateTime.now().plusDays(jwtProperties.getRefreshExpirationDays())));
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new AppException(ErrorCode.INTERNAL_ERROR);
        }
    }
}