package com.haichann.url_shortener.notification.service;

import com.haichann.url_shortener.common.exception.AppException;
import com.haichann.url_shortener.common.exception.ErrorCode;
import com.haichann.url_shortener.notification.repository.NotificationTemplateRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
@Slf4j
public class VerificationMailSender {
    private final NotificationTemplateRepo templates;
    private final ObjectProvider<JavaMailSender> senders;
    private final ResourceLoader resources;
    private final Environment environment;

    public void send(String recipient, String key, String code) {
        JavaMailSender sender = senders.getIfAvailable();
        String from = environment.getProperty("app.mail.from", "");
        String host = environment.getProperty("spring.mail.host", "");
        if (sender == null || host.isBlank() || "smtp.example.com".equalsIgnoreCase(host) || from.isBlank()) {
            log.warn("Verification email not sent: configure SPRING_MAIL_HOST and APP_MAIL_FROM.");
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "error.verification_email_unavailable");
        }
        var template = templates.findByTemplateKeyAndChannelAndIsActiveTrueAndIsDeletedFalse(key, "EMAIL")
                .orElseThrow(() -> {
                    log.warn("Verification email not sent: no active EMAIL template for {}.", key);
                    return new AppException(ErrorCode.SERVICE_UNAVAILABLE, "error.verification_email_unavailable");
                });
        try {
            String body = resources.getResource(template.getTemplatePath()).getContentAsString(StandardCharsets.UTF_8);
            var message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(recipient);
            message.setSubject(template.getSubjectTemplate());
            message.setText(body.replace("{{code}}", code));
            sender.send(message);
        } catch (IOException | MailException ex) {
            // Mail exception details may contain the recipient or SMTP credentials.
            log.warn("Verification email not sent for {}: {}.", key, ex.getClass().getSimpleName());
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "error.verification_email_unavailable");
        }
    }
}
