package com.haichann.url_shortener.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationEmailRequest(@NotBlank(message = "validation.not_blank")
                                       @Email(message = "validation.email.invalid")
                                       @Size(max = 254, message = "validation.max_length") String email) {}
