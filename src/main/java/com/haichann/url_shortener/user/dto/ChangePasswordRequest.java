package com.haichann.url_shortener.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.FieldDefaults;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Schema(description = "Password change request.")
public class ChangePasswordRequest {

    @Schema(description = "Current password.", accessMode = Schema.AccessMode.WRITE_ONLY)
    @NotBlank(message = "validation.not_blank")
    @ToString.Exclude
    String currentPassword;

    @Schema(description = "New password with uppercase, lowercase, number, and special character.", example = "NewPassword@123", minLength = 8)
    @NewPassword
    @ToString.Exclude
    String newPassword;
}
