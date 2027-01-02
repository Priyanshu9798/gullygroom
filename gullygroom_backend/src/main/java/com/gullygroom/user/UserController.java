package com.gullygroom.user;

import com.gullygroom.auth.AuthDtos;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.config.AuthProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for authenticated user profile, password, session, and admin status endpoints.
 */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "Authenticated user profile, active sessions, and admin status management")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final UserService userService;
    private final RefreshSessionService refreshSessionService;
    private final AuthProperties authProperties;

    public UserController(
            UserService userService,
            RefreshSessionService refreshSessionService,
            AuthProperties authProperties
    ) {
        this.userService = userService;
        this.refreshSessionService = refreshSessionService;
        this.authProperties = authProperties;
    }

    @DeleteMapping("/me")
    @Operation(summary = "Schedule deletion of the current customer account")
    public UserDtos.DeleteAccountResponse deleteMe(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UserDtos.DeleteAccountRequest body,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        UserService.AccountDeletionReceipt receipt = userService.deleteCustomerAccount(
                userId, body.currentPassword(), body.reason(), request);
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString());
        return new UserDtos.DeleteAccountResponse(receipt.restoreUntil(), receipt.restoreToken());
    }

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user profile")
    public UserDtos.UserMeResponse me(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.parseLong(jwt.getSubject());
        return UserDtos.UserMeResponse.from(userService.getCurrentUser(userId));
    }

    @PatchMapping("/me")
    @Operation(summary = "Update current user profile and reminder preferences")
    public UserDtos.UserMeResponse updateMe(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UserDtos.UpdateProfileRequest body
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        return UserDtos.UserMeResponse.from(
                userService.updateProfile(
                        userId, body.fullName(), body.reminderChannel(), body.reminderLeadMinutes()));
    }

    @PostMapping("/me/change-password")
    @Operation(summary = "Change password and revoke all active refresh sessions")
    public AuthDtos.MessageResponse changePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UserDtos.ChangePasswordRequest body,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        userService.changePassword(userId, body.currentPassword(), body.newPassword(), request);
        ResponseCookie cleared = ResponseCookie.from(authProperties.cookie().name(), "")
                .httpOnly(true)
                .secure(authProperties.cookie().secure())
                .sameSite(authProperties.cookie().sameSite())
                .path(authProperties.cookie().path())
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cleared.toString());
        return new AuthDtos.MessageResponse("Password changed. Please sign in again.");
    }

    @GetMapping("/me/sessions")
    @Operation(summary = "List active refresh sessions for the current user")
    public List<UserDtos.SessionResponse> listSessions(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.parseLong(jwt.getSubject());
        return refreshSessionService.listActiveSessions(userId).stream()
                .map(s -> new UserDtos.SessionResponse(
                        s.getId(),
                        s.getId().toString().equals(jwt.getClaimAsString("sid")), s.getDeviceLabel(),
                        s.getIpAddress(),
                        s.getCreatedAt(),
                        s.getLastUsedAt(),
                        s.getExpiresAt()))
                .toList();
    }

    @DeleteMapping("/me/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke a specific active refresh session")
    public void revokeSession(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID sessionId
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        refreshSessionService.revokeSessionForUser(userId, sessionId);
    }

    @GetMapping("/lookup")
    public UserService.AccountPage lookup(@org.springframework.web.bind.annotation.RequestParam String prefix,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page) {
        return userService.lookup(prefix, page);
    }

    @PatchMapping("/{userId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: update a user's account status (ACTIVE, SUSPENDED, BANNED, DELETED)")
    public void updateUserStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long userId,
            @Valid @RequestBody UserDtos.AdminUpdateUserStatusRequest body,
            HttpServletRequest request
    ) {
        Long adminId = Long.parseLong(jwt.getSubject());
        userService.updateAccountStatus(adminId, userId, body.status(), body.reason(), request);
    }

    private ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(authProperties.cookie().name(), "")
                .httpOnly(true)
                .secure(authProperties.cookie().secure())
                .sameSite(authProperties.cookie().sameSite())
                .path(authProperties.cookie().path())
                .maxAge(0)
                .build();
    }
}
