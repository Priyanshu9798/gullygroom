package com.gullygroom.auth;

import com.gullygroom.config.AuthProperties;
import com.gullygroom.user.UserAccount;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for authentication, verification, session rotation, and password recovery.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Registration, OTP verification, JWT login, refresh rotation, and password recovery")
public class AuthController {

    private final AuthService authService;
    private final AuthProperties authProperties;
    private final com.gullygroom.operations.CustomerReferrals referrals;
    private final com.gullygroom.operations.SalonReferrals salonReferrals;

    public AuthController(AuthService authService, AuthProperties authProperties, com.gullygroom.operations.CustomerReferrals referrals, com.gullygroom.operations.SalonReferrals salonReferrals) {
        this.authService = authService;
        this.authProperties = authProperties;
        this.referrals = referrals;
        this.salonReferrals=salonReferrals;
    }

    @GetMapping("/csrf")
    @Operation(summary = "Retrieve CSRF token", description = "Issues XSRF-TOKEN cookie and returns header metadata.")
    public AuthDtos.CsrfTokenResponse csrf(CsrfToken csrfToken) {
        return new AuthDtos.CsrfTokenResponse(
                csrfToken.getToken(),
                csrfToken.getHeaderName(),
                csrfToken.getParameterName());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a CUSTOMER, STAFF or OWNER account")
    public AuthDtos.RegisterResponse register(
            @Valid @RequestBody AuthDtos.RegisterRequest body,
            HttpServletRequest request
    ) {
        if(body.role()==com.gullygroom.user.UserRole.CUSTOMER) referrals.validateForRegistration(body.referralCode(), body.role().name());
        else if(body.role()==com.gullygroom.user.UserRole.OWNER) salonReferrals.validateForRegistration(body.referralCode());
        UserAccount account = authService.register(
                body.fullName(),
                body.email(),
                body.password(),
                body.mobile(),
                body.role(),
                body.termsAccepted(),
                request);
        if(body.role()==com.gullygroom.user.UserRole.CUSTOMER) referrals.attach(account.getId(), body.referralCode());
        if(body.role()==com.gullygroom.user.UserRole.OWNER) salonReferrals.attachOwner(account.getId(),body.referralCode());
        return new AuthDtos.RegisterResponse(
                account.getId(),
                account.getEmail(),
                account.getRole(),
                account.getAccountStatus(),
                account.isEmailVerified(),
                "Registration successful. Check your email for the 6-digit verification code.");
    }

    @PostMapping("/verify-email")
    @Operation(summary = "Verify email address using 6-digit OTP")
    public AuthDtos.MessageResponse verifyEmail(
            @Valid @RequestBody AuthDtos.VerifyEmailRequest body,
            HttpServletRequest request
    ) {
        authService.verifyEmail(body.email(), body.otp(), request);
        return new AuthDtos.MessageResponse("Email verified. You can now sign in.");
    }

    @PostMapping("/resend-email-otp")
    @Operation(summary = "Resend email verification OTP")
    public AuthDtos.MessageResponse resendEmailOtp(
            @Valid @RequestBody AuthDtos.ResendEmailOtpRequest body,
            HttpServletRequest request
    ) {
        authService.resendEmailOtp(body.email(), request);
        return new AuthDtos.MessageResponse(
                "If an unverified account exists for that email, a new verification code has been sent.");
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in with email or verified mobile number and password")
    public ResponseEntity<AuthDtos.TokenResponse> login(
            @Valid @RequestBody AuthDtos.LoginRequest body,
            HttpServletRequest request
    ) {
        RefreshSessionService.IssuedTokens tokens =
                authService.login(body.identifier(), body.password(), request);
        return buildTokenResponse(tokens);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate HttpOnly refresh cookie and issue a new access JWT")
    public ResponseEntity<AuthDtos.TokenResponse> refresh(HttpServletRequest request) {
        String rawRefresh = extractRefreshCookie(request);
        RefreshSessionService.IssuedTokens tokens = authService.refresh(rawRefresh, request);
        return buildTokenResponse(tokens);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke current refresh session and clear cookie")
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logout(extractRefreshCookie(request), request);
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString());
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke all active refresh sessions for the signed-in user")
    public void logoutAll(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        authService.logoutAll(userId, request);
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString());
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request a password reset token")
    public AuthDtos.MessageResponse forgotPassword(
            @Valid @RequestBody AuthDtos.ForgotPasswordRequest body,
            HttpServletRequest request
    ) {
        authService.forgotPassword(body.email(), request);
        return new AuthDtos.MessageResponse(
                "If an eligible account exists for that email, password reset instructions have been sent.");
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset password using a single-use reset token")
    public AuthDtos.MessageResponse resetPassword(
            @Valid @RequestBody AuthDtos.ResetPasswordRequest body,
            HttpServletRequest request
    ) {
        authService.resetPassword(body.token(), body.newPassword(), request);
        return new AuthDtos.MessageResponse(
                "Password has been reset. Please sign in with your new password.");
    }

    @PostMapping("/mobile/send-otp")
    @Operation(summary = "Send optional SMS verification OTP for the signed-in user")
    public AuthDtos.MessageResponse sendMobileOtp(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AuthDtos.SendMobileOtpRequest body,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        authService.sendMobileOtp(userId, body.mobile(), body.currentPassword(), request);
        return new AuthDtos.MessageResponse("Verification code sent to your mobile number.");
    }

    @PostMapping("/mobile/verify-otp")
    @Operation(summary = "Verify mobile number using 6-digit SMS OTP")
    public AuthDtos.MessageResponse verifyMobileOtp(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AuthDtos.VerifyMobileOtpRequest body,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        authService.verifyMobileOtp(userId, body.mobile(), body.otp(), request);
        return new AuthDtos.MessageResponse("Mobile number verified.");
    }

    @PostMapping("/staff-invitations/accept")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Accept a staff invitation token and provision STAFF account")
    public AuthDtos.RegisterResponse acceptStaffInvitation(
            @Valid @RequestBody AuthDtos.AcceptStaffInvitationRequest body,
            HttpServletRequest request
    ) {
        UserAccount staff = authService.acceptStaffInvitation(
                body.token(), body.fullName(), body.password(), request);
        return new AuthDtos.RegisterResponse(
                staff.getId(),
                staff.getEmail(),
                staff.getRole(),
                staff.getAccountStatus(),
                staff.isEmailVerified(),
                "Staff account activated. You can now sign in.");
    }

    private ResponseEntity<AuthDtos.TokenResponse> buildTokenResponse(
            RefreshSessionService.IssuedTokens tokens
    ) {
        ResponseCookie cookie = ResponseCookie
                .from(authProperties.cookie().name(), tokens.rawRefreshToken())
                .httpOnly(true)
                .secure(authProperties.cookie().secure())
                .sameSite(authProperties.cookie().sameSite())
                .path(authProperties.cookie().path())
                .maxAge(authProperties.refresh().ttlSeconds())
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new AuthDtos.TokenResponse(
                        tokens.accessToken(), "Bearer", tokens.expiresInSeconds()));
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

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String cookieName = authProperties.cookie().name();
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
