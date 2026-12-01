package com.haichann.url_shortener.auth.dto;

import com.haichann.url_shortener.user.dto.NewPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank(message = "validation.not_blank")
        @Email(message = "validation.email.invalid")
        @Size(max = 254, message = "validation.max_length")
        String email,
        @NotBlank(message = "error.password_reset_invalid")
        @Pattern(regexp = "[0-9]{6}", message = "error.password_reset_invalid")
        String code,
        @NewPassword String newPassword
) {}
