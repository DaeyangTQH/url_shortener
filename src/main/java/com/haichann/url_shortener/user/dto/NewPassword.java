package com.haichann.url_shortener.user.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

@Documented
@Target(FIELD)
@Retention(RUNTIME)
@NotBlank(message = "validation.not_blank")
@Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{8,}$",
        message = "validation.password.invalid")
@Constraint(validatedBy = NewPassword.BCryptLength.class)
public @interface NewPassword {
    String message() default "validation.password.max_bytes";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};

    class BCryptLength implements ConstraintValidator<NewPassword, String> {
        private static final int MAX_BYTES = 72;

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            int length = value.length();
            if (length > MAX_BYTES) {
                return false;
            }

            int bytes = 0;
            for (int i = 0; i < length; i++) {
                char ch = value.charAt(i);
                if (ch < 0x80) {
                    bytes++;
                } else if (ch < 0x800) {
                    bytes += 2;
                } else if (!Character.isSurrogate(ch)) {
                    bytes += 3;
                } else if (i + 1 < length && Character.isSurrogatePair(ch, value.charAt(i + 1))) {
                    bytes += 4;
                    i++;
                } else {
                    // Java's UTF-8 encoder replaces an unpaired surrogate with a one-byte '?'.
                    bytes++;
                }
                if (bytes > MAX_BYTES) {
                    return false;
                }
            }
            return true;
        }
    }
}
