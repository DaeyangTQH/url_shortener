package com.haichann.url_shortener.user.dto;

import jakarta.validation.constraints.NotBlank;

public record GoogleLinkStartRequest(
        @NotBlank(message = "validation.not_blank") String code,
        @NotBlank(message = "validation.not_blank") String currentPassword
) {}
