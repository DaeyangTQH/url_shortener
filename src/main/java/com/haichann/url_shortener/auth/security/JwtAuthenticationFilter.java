package com.haichann.url_shortener.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.haichann.url_shortener.common.base.ErrorResponse;
import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.user.enums.UserStatus;
import com.haichann.url_shortener.user.repository.UserRepo;
import com.haichann.url_shortener.auth.service.AccessTokenBlacklistService;
import com.nimbusds.jwt.JWTClaimsSet;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.context.MessageSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    JwtHelper jwtHelper;
    UserRepo userRepo;
    AccessTokenBlacklistService accessTokenBlacklistService;
    ObjectMapper objectMapper;
    MessageSource messageSource;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authorizationHeader = request.getHeader("Authorization");

        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length());
        try {
            JWTClaimsSet claims = jwtHelper.validateTokenAndGetClaims(token);
            if (accessTokenBlacklistService.isBlacklisted(claims.getJWTID())) {
                throw new AppException(ErrorCode.TOKEN_REVOKED);
            }
            long credentialsVersion = JwtHelper.credentialsVersion(claims);
            userRepo.getUserByEmail(claims.getSubject())
                    .filter(user -> UserStatus.ACTIVE.equals(user.getStatus()))
                    .ifPresent(user -> {
                        if (user.getCredentialsVersion() != credentialsVersion) {
                            throw new AppException(ErrorCode.TOKEN_REVOKED);
                        }

                        String roleName = user.getRole() == null ? "" : user.getRole().getRoleName();
                        var authorities = roleName.isBlank()
                                ? List.<SimpleGrantedAuthority>of()
                                : List.of(new SimpleGrantedAuthority(roleName));

                        var authentication = new UsernamePasswordAuthenticationToken(
                                user.getEmail(),
                                null,
                                authorities
                        );
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    });
        } catch (AppException exception) {
            response.setStatus(exception.getErrorCode().getStatusCode().value());
            response.setContentType("application/json");
            response.getWriter().write(objectMapper.writeValueAsString(ErrorResponse.builder()
                    .message(messageSource.getMessage(exception.getMessage(), null, exception.getMessage(), Locale.ROOT))
                    .error(exception.getErrorCode().name())
                    .timestamp(Instant.now())
                    .path(request.getRequestURI())
                    .build()));
            return;
        }

        filterChain.doFilter(request, response);
    }
}
