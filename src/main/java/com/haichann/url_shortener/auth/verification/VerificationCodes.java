package com.haichann.url_shortener.auth.verification;

import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.common.security.HmacService;
import com.haichann.url_shortener.notification.service.VerificationMailSender;
import com.haichann.url_shortener.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VerificationCodes {
    private static final DefaultRedisScript<Long> ISSUE = new DefaultRedisScript<>("""
            if not redis.call('SET', KEYS[2], '1', 'NX', 'EX', 60) then return 0 end
            redis.call('HSET', KEYS[1], 'challengeId', ARGV[1], 'codeMac', ARGV[2], 'attempts', 5)
            redis.call('EXPIRE', KEYS[1], 600)
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> CHECK = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'challengeId') ~= ARGV[1] then return 0 end
            if redis.call('HGET', KEYS[1], 'codeMac') == ARGV[2] then
                redis.call('DEL', KEYS[1]); return 1
            end
            if redis.call('HINCRBY', KEYS[1], 'attempts', -1) <= 0 then redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> CLEAR_FAILED = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'challengeId') == ARGV[1] then redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);

    private static final SecureRandom RANDOM = new SecureRandom();
    private final StringRedisTemplate redis;
    private final HmacService hmac;
    private final VerificationMailSender mail;

    public void sendRegistration(String email) {
        send(registrationKey(email), email, VerificationPurpose.VERIFY_REGISTRATION_EMAIL);
    }

    public void verifyRegistration(String email, String code) {
        verify(registrationKey(email), code);
    }

    public void send(User user, VerificationPurpose purpose) {
        send(key(user, purpose), user.getEmail(), purpose);
    }

    private void send(String key, String email, VerificationPurpose purpose) {
        String challenge = UUID.randomUUID().toString();
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        if (!Long.valueOf(1).equals(redis.execute(ISSUE, List.of(key, key + ":cooldown"), challenge,
                hmac.sign(key + ':' + challenge + ':' + code)))) {
            throw new AppException(ErrorCode.RATE_LIMITED);
        }
        try {
            mail.send(email, purpose.name(), code);
        } catch (AppException ex) {
            redis.execute(CLEAR_FAILED, List.of(key), challenge);
            throw ex;
        }
    }

    public void verify(User user, VerificationPurpose purpose, String code) {
        verify(key(user, purpose), code);
    }

    private void verify(String key, String code) {
        Object challenge = redis.opsForHash().get(key, "challengeId");
        if (challenge == null || !Long.valueOf(1).equals(redis.execute(CHECK, List.of(key), challenge.toString(),
                hmac.sign(key + ':' + challenge + ':' + code)))) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "error.verification_code_invalid");
        }
    }

    private String registrationKey(String email) {
        return "account-verification:" + VerificationPurpose.VERIFY_REGISTRATION_EMAIL + ':' + hmac.hashEmail(email);
    }

    private static String key(User user, VerificationPurpose purpose) {
        return "account-verification:" + purpose + ':' + user.getId();
    }
}
