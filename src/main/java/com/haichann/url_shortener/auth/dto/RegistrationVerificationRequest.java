package com.haichann.url_shortener.auth.dto;

import com.haichann.url_shortener.user.dto.NewPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegistrationVerificationRequest(
        @NotBlank(message = "validation.not_blank")
        @Email(message = "validation.email.invalid")
        @Size(max = 254, message = "validation.max_length") String email,
        @NotBlank @Pattern(regexp = "[0-9]{6}") String code,
        @NotBlank(message = "validation.not_blank")
        @Size(min = 3, max = 50, message = "validation.username.size") String username,
        @NewPassword String password) {}
