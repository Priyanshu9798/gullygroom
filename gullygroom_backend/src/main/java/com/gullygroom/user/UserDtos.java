package com.gullygroom.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * Request and response DTOs for authenticated user management endpoints.
 */
public final class UserDtos {

    private UserDtos() {
    }

    public record UserMeResponse(
            Long id,
            String email,
            String mobileE164,
            UserRole role,
            AccountStatus accountStatus,
            boolean emailVerified,
            boolean mobileVerified,
            String fullName,
            ReminderChannel reminderChannel,
            int reminderLeadMinutes,
            Instant lastLoginAt,
            Instant createdAt
    ) {
        public static UserMeResponse from(UserService.UserProfileView view) {
            UserAccount a = view.account();
            UserProfile p = view.profile();
            return new UserMeResponse(
                    a.getId(),
                    a.getEmail(),
                    a.getMobileE164(),
                    a.getRole(),
                    a.getAccountStatus(),
                    a.isEmailVerified(),
                    a.isMobileVerified(),
                    p.getFullName(),
                    p.getReminderChannel(),
                    p.getReminderLeadMinutes(),
                    a.getLastLoginAt(),
                    a.getCreatedAt());
        }
    }

    public record UpdateProfileRequest(
            @Size(max = 120) String fullName,
            ReminderChannel reminderChannel,
            @Positive Integer reminderLeadMinutes
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required")
            String currentPassword,

            @NotBlank(message = "New password is required")
            @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters")
            String newPassword
    ) {
        @Override public String toString() { return "ChangePasswordRequest[redacted]"; }
    }

    public record SessionResponse(
            UUID id,
            boolean current, String deviceLabel,
            String ipAddress,
            Instant createdAt,
            Instant lastUsedAt,
            Instant expiresAt
    ) {
    }

    public record AdminUpdateUserStatusRequest(
            @NotNull AccountStatus status,
            @NotBlank @Size(max = 200) String reason
    ) {
    }
}
