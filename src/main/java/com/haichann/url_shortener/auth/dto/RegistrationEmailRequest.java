package com.haichann.url_shortener.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationEmailRequest(@NotBlank @Email @Size(max = 254) String email) {}
