package com.haichann.url_shortener.user.service.impl;

import com.haichann.url_shortener.auth.dto.ResetPasswordRequest;
import com.haichann.url_shortener.auth.repository.RefreshTokenRepo;
import com.haichann.url_shortener.auth.verification.VerificationCodes;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.common.ratelimit.RateLimitPolicy;
import com.haichann.url_shortener.common.ratelimit.RateLimitService;
import com.haichann.url_shortener.common.security.HmacService;
import com.haichann.url_shortener.user.mapper.UserMapper;
import com.haichann.url_shortener.user.dto.ChangePasswordRequest;
import com.haichann.url_shortener.user.dto.SetupPasswordRequest;
import com.haichann.url_shortener.user.dto.UpdateMyInfoRequest;
import com.haichann.url_shortener.user.dto.ProfileDTO;
import com.haichann.url_shortener.user.entity.User;
import com.haichann.url_shortener.user.enums.AuthProvider;
import com.haichann.url_shortener.user.enums.UserStatus;
import com.haichann.url_shortener.user.repository.UserIdentityRepo;
import com.haichann.url_shortener.user.repository.UserRepo;
import com.haichann.url_shortener.user.service.UserService;
import jakarta.annotation.PreDestroy;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static com.haichann.url_shortener.auth.verification.VerificationPurpose.INITIAL_PASSWORD;
import static com.haichann.url_shortener.auth.verification.VerificationPurpose.RESET_PASSWORD;

@Service
@Slf4j
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserServiceImpl implements UserService {

    UserRepo userRepo;
    UserMapper userMapper;
    PasswordEncoder passwordEncoder;
    UserIdentityRepo userIdentityRepo;
    RefreshTokenRepo refreshTokenRepo;
    VerificationCodes verificationCodes;
    RateLimitService rateLimitService;
    HmacService hmac;
    ExecutorService passwordResetExecutor = new ThreadPoolExecutor(
            2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
            new CustomizableThreadFactory("password-reset-"));

    @Override
    public ProfileDTO getMyProfile(String email) {
        return toProfile(getUserByEmailOrThrow(email));
    }

    @Override
    @Transactional
    public ProfileDTO updateMyInfo(String email, UpdateMyInfoRequest request) {
        User currentUser = lockUserByEmailOrThrow(email);
        String username = request.getUsername();
        if (username != null && !username.equals(currentUser.getUsername()) && userRepo.existsByUsername(username)) {
            throw new AppException(ErrorCode.CONFLICT, "error.username_exists");
        }
        userMapper.updateProfile(request, currentUser);
        return toProfile(currentUser);
    }

    @Override
    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User currentUser = lockUserByEmailOrThrow(email);
        if (!UserStatus.ACTIVE.equals(currentUser.getStatus())) {
            throw new AppException(ErrorCode.PERMISSION_DENIED);
        }
        if (currentUser.getPasswordHash() == null) {
            throw new AppException(ErrorCode.CONFLICT, "error.password_not_set");
        }
        if (!passwordEncoder.matches(request.getCurrentPassword(), currentUser.getPasswordHash())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "error.current_password_incorrect");
        }
        replacePasswordAndRevokeSessions(currentUser, request.getNewPassword());
    }

    @Override
    public void sendPasswordSetupCode(String email) {
        User user = userRepo.getUserByEmail(email).orElseThrow(UserServiceImpl::passwordSetupUnavailable);
        requirePasswordSetup(user);
        rateLimitService.requireAllowed(RateLimitPolicy.SETUP_PASSWORD, user.getId().toString());
        verificationCodes.send(user, INITIAL_PASSWORD);
    }

    @Override
    @Transactional
    public void setupPassword(String email, SetupPasswordRequest request) {
        User user = userRepo.lockByEmail(email).orElseThrow(UserServiceImpl::passwordSetupUnavailable);
        requirePasswordSetup(user);
        verificationCodes.verify(user, INITIAL_PASSWORD, request.code());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
    }

    @Override
    public void requestPasswordReset(String email) {
        if (!rateLimitService.allow(RateLimitPolicy.RESET_PASSWORD, hmac.hashEmail(email))) {
            return;
        }
        try {
            passwordResetExecutor.execute(() -> deliverPasswordResetCode(email));
        } catch (RejectedExecutionException ex) {
            log.warn("Password reset delivery queue is full or shutting down");
        }
    }

    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        User user = userRepo.lockByEmail(request.email())
                .filter(UserServiceImpl::hasActivePassword)
                .orElseThrow(UserServiceImpl::invalidPasswordReset);
        try {
            verificationCodes.verify(user, RESET_PASSWORD, request.code());
        } catch (AppException ex) {
            if (ex.getErrorCode() == ErrorCode.INVALID_REQUEST) {
                throw invalidPasswordReset();
            }
            throw ex;
        }
        replacePasswordAndRevokeSessions(user, request.newPassword());
    }

    @Override
    @Transactional
    public void deactivateMyAccount(String email) {
        User currentUser = lockUserByEmailOrThrow(email);
        currentUser.setStatus(UserStatus.INACTIVE);
    }

    @PreDestroy
    void stopPasswordResetDelivery() {
        passwordResetExecutor.shutdownNow();
    }

    private void deliverPasswordResetCode(String email) {
        try {
            userRepo.getUserByEmail(email).filter(UserServiceImpl::hasActivePassword)
                    .ifPresent(user -> verificationCodes.send(user, RESET_PASSWORD));
        } catch (AppException ex) {
            if (ex.getErrorCode() != ErrorCode.RATE_LIMITED) {
                log.warn("Could not deliver password reset verification");
            }
        } catch (RuntimeException ex) {
            log.warn("Could not deliver password reset verification");
        }
    }

    private void replacePasswordAndRevokeSessions(User user, String password) {
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setCredentialsVersion(user.getCredentialsVersion() + 1);
        refreshTokenRepo.revokeAllForUser(user.getId(), LocalDateTime.now());
    }

    private void requirePasswordSetup(User user) {
        if (!UserStatus.ACTIVE.equals(user.getStatus()) || user.getPasswordHash() != null
                || !Boolean.TRUE.equals(user.getEmailVerified()) || !hasGoogleIdentity(user)) {
            throw passwordSetupUnavailable();
        }
    }

    private static boolean hasActivePassword(User user) {
        return UserStatus.ACTIVE.equals(user.getStatus()) && user.getPasswordHash() != null;
    }

    private static AppException passwordSetupUnavailable() {
        return new AppException(ErrorCode.CONFLICT, "error.password_setup_unavailable");
    }

    private static AppException invalidPasswordReset() {
        return new AppException(ErrorCode.INVALID_REQUEST, "error.password_reset_invalid");
    }

    private ProfileDTO toProfile(User user) {
        return userMapper.toProfileDTO(user, hasGoogleIdentity(user));
    }

    private boolean hasGoogleIdentity(User user) {
        return userIdentityRepo.findByUserIdAndProvider(user.getId(), AuthProvider.GOOGLE).isPresent();
    }

    private User lockUserByEmailOrThrow(String email) {
        return userRepo.lockByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "error.user_not_found"));
    }

    private User getUserByEmailOrThrow(String email) {
        return userRepo.getUserByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "error.user_not_found"));
    }
}
