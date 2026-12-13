package com.gullygroom.auth;

import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request and response DTOs for authentication endpoints.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "Full name is required")
            @Size(max = 120, message = "Full name must not exceed 120 characters")
            String fullName,

            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters")
            String password,

            String mobile,

            @NotNull(message = "Role is required")
            UserRole role,

            boolean termsAccepted
    ) {
    }

    public record RegisterResponse(
            Long userId,
            String email,
            UserRole role,
            AccountStatus accountStatus,
            boolean emailVerified,
            String message
    ) {
    }

    public record VerifyEmailRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email,

            @NotBlank(message = "Verification code is required")
            @Pattern(regexp = "^\\d{6}$", message = "Verification code must be 6 digits")
            String otp
    ) {
    }

    public record ResendEmailOtpRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "Email or verified mobile number is required")
            String identifier,

            @NotBlank(message = "Password is required")
            String password
    ) {
    }

    public record TokenResponse(
            String accessToken,
            String tokenType,
            long expiresInSeconds
    ) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email
    ) {
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Reset token is required")
            String token,

            @NotBlank(message = "New password is required")
            @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters")
            String newPassword
    ) {
    }

    public record SendMobileOtpRequest(
            @NotBlank(message = "Mobile number is required")
            String mobile,

            String currentPassword
    ) {
    }

    public record VerifyMobileOtpRequest(
            @NotBlank(message = "Mobile number is required")
            String mobile,

            @NotBlank(message = "Verification code is required")
            @Pattern(regexp = "^\\d{6}$", message = "Verification code must be 6 digits")
            String otp
    ) {
    }

    public record AcceptStaffInvitationRequest(
            @NotBlank(message = "Invitation token is required")
            String token,

            @NotBlank(message = "Full name is required")
            @Size(max = 120)
            String fullName,

            @NotBlank(message = "Password is required")
            @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters")
            String password
    ) {
    }

    public record MessageResponse(String message) {
    }

    public record CsrfTokenResponse(String token, String headerName, String parameterName) {
    }
}
