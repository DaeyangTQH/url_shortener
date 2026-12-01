package com.haichann.url_shortener.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record SetupPasswordRequest(
        @NotBlank(message = "validation.not_blank")
        @Pattern(regexp = "[0-9]{6}", message = "validation.failed")
        String code,
        @NewPassword String newPassword
) {}
