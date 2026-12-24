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

            boolean termsAccepted,
            @Size(max=24) String referralCode
    ) {
        @Override public String toString() { return "RegisterRequest[redacted]"; }
    }

    public record RegisterResponse(
            Long userId,
            String email,
            UserRole role,
            AccountStatus accountStatus,
            boolean emailVerified,
            String message
    ) {
        @Override public String toString() { return "RegisterResponse[redacted]"; }
    }

    public record VerifyEmailRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email,

            @NotBlank(message = "Verification code is required")
            @Pattern(regexp = "^\\d{6}$", message = "Verification code must be 6 digits")
            String otp
    ) {
        @Override public String toString() { return "VerifyEmailRequest[redacted]"; }
    }

    public record ResendEmailOtpRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email
    ) {
        @Override public String toString() { return "ResendEmailOtpRequest[redacted]"; }
    }

    public record LoginRequest(
            @NotBlank(message = "Email or verified mobile number is required")
            String identifier,

            @NotBlank(message = "Password is required")
            String password
    ) {
        @Override public String toString() { return "LoginRequest[redacted]"; }
    }

    public record TokenResponse(
            String accessToken,
            String tokenType,
            long expiresInSeconds
    ) {
        @Override public String toString() { return "TokenResponse[redacted]"; }
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email
    ) {
        @Override public String toString() { return "ForgotPasswordRequest[redacted]"; }
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Reset token is required")
            String token,

            @NotBlank(message = "New password is required")
            @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters")
            String newPassword
    ) {
        @Override public String toString() { return "ResetPasswordRequest[redacted]"; }
    }

    public record SendMobileOtpRequest(
            @NotBlank(message = "Mobile number is required")
            String mobile,

            String currentPassword
    ) {
        @Override public String toString() { return "SendMobileOtpRequest[redacted]"; }
    }

    public record VerifyMobileOtpRequest(
            @NotBlank(message = "Mobile number is required")
            String mobile,

            @NotBlank(message = "Verification code is required")
            @Pattern(regexp = "^\\d{6}$", message = "Verification code must be 6 digits")
            String otp
    ) {
        @Override public String toString() { return "VerifyMobileOtpRequest[redacted]"; }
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
        @Override public String toString() { return "AcceptStaffInvitationRequest[redacted]"; }
    }

    public record MessageResponse(String message) {
        @Override public String toString() { return "MessageResponse[redacted]"; }
    }

    public record CsrfTokenResponse(String token, String headerName, String parameterName) {
        @Override public String toString() { return "CsrfTokenResponse[redacted]"; }
    }
}
