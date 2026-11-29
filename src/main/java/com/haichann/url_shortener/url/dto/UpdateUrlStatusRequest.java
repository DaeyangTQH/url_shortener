package com.haichann.url_shortener.url.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateUrlStatusRequest(@NotNull(message = "validation.not_null") Boolean active) {
}
