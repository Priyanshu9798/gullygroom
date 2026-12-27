package com.gullygroom.auth.mfa;

import com.gullygroom.auth.AuthDtos;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.config.AuthProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/mfa")
@Tag(name = "Administrator MFA", description = "Mandatory TOTP MFA enrollment, verification, recovery, and step-up reauthentication")
public class AdminMfaController {

    private final AdminMfaService mfaService;
    private final AuthProperties authProperties;

    public AdminMfaController(AdminMfaService mfaService, AuthProperties authProperties) {
        this.mfaService = mfaService;
        this.authProperties = authProperties;
    }

    public record CodeRequest(@NotBlank String code) {
    }

    public record RecoveryRequest(@NotBlank String recoveryCode) {
    }

    public record EnrollmentConfirmResponse(AuthDtos.TokenResponse token, List<String> recoveryCodes) {
    }

    public record RecoveryCodesResponse(List<String> recoveryCodes) {
    }

    public record ReplacementStartRequest(@NotBlank String currentPassword, String currentCode, String recoveryCode) {}
    public record ReplacementConfirmRequest(@NotBlank String challengeId, @NotBlank String code) {}
    public record ReplacementCancelRequest(@NotBlank String challengeId) {}

    @GetMapping("/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'ADMIN_MFA_PENDING')")
    @Operation(summary = "Check administrator MFA enrollment and allowlist status")
    public AdminMfaService.MfaStatus status(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.parseLong(jwt.getSubject());
        return mfaService.getStatus(userId);
    }

    @PostMapping("/enroll")
    @PreAuthorize("hasAnyRole('ADMIN', 'ADMIN_MFA_PENDING')")
    @Operation(summary = "Begin TOTP MFA enrollment for an administrator")
    public AdminMfaService.EnrollmentSetup startEnrollment(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        return mfaService.startEnrollment(userId, request);
    }

    @PostMapping("/enroll/confirm")
    @PreAuthorize("hasAnyRole('ADMIN', 'ADMIN_MFA_PENDING')")
    @Operation(summary = "Confirm TOTP MFA enrollment, issue recovery codes and MFA-verified session")
    public ResponseEntity<EnrollmentConfirmResponse> confirmEnrollment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CodeRequest body,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        AdminMfaService.EnrollmentResult result = mfaService.confirmEnrollment(userId, body.code(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(result.tokens().rawRefreshToken()).toString())
                .body(new EnrollmentConfirmResponse(
                        new AuthDtos.TokenResponse(result.tokens().accessToken(), "Bearer", result.tokens().expiresInSeconds()),
                        result.recoveryCodes()));
    }

    @PostMapping("/verify")
    @PreAuthorize("hasAnyRole('ADMIN', 'ADMIN_MFA_PENDING')")
    @Operation(summary = "Verify TOTP code and issue an MFA-verified administrator session")
    public ResponseEntity<AuthDtos.TokenResponse> verify(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CodeRequest body,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        RefreshSessionService.IssuedTokens tokens = mfaService.verifyTotp(userId, body.code(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(tokens.rawRefreshToken()).toString())
                .body(new AuthDtos.TokenResponse(tokens.accessToken(), "Bearer", tokens.expiresInSeconds()));
    }

    @PostMapping("/recovery")
    @PreAuthorize("hasAnyRole('ADMIN', 'ADMIN_MFA_PENDING')")
    @Operation(summary = "Verify a single-use recovery code and issue an MFA-verified administrator session")
    public ResponseEntity<AuthDtos.TokenResponse> recovery(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RecoveryRequest body,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        RefreshSessionService.IssuedTokens tokens = mfaService.verifyRecoveryCode(userId, body.recoveryCode(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(tokens.rawRefreshToken()).toString())
                .body(new AuthDtos.TokenResponse(tokens.accessToken(), "Bearer", tokens.expiresInSeconds()));
    }

    @PostMapping("/reauth")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Step-up TOTP reauthentication for sensitive financial and security operations")
    public ResponseEntity<AuthDtos.TokenResponse> reauth(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CodeRequest body,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        RefreshSessionService.IssuedTokens tokens = mfaService.reauthenticate(userId, body.code(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(tokens.rawRefreshToken()).toString())
                .body(new AuthDtos.TokenResponse(tokens.accessToken(), "Bearer", tokens.expiresInSeconds()));
    }

    @PostMapping("/recovery-codes/regenerate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Regenerate single-use recovery codes (requires fresh MFA)")
    public RecoveryCodesResponse regenerateRecoveryCodes(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) {
        Long userId = Long.parseLong(jwt.getSubject());
        return new RecoveryCodesResponse(mfaService.regenerateRecoveryCodes(userId, jwt, request));
    }

    @PostMapping("/replacement/start")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminMfaService.ReplacementStart startReplacement(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReplacementStartRequest body, HttpServletRequest request) {
        return mfaService.startReplacement(Long.parseLong(jwt.getSubject()), sessionId(jwt), body.currentPassword(), body.currentCode(), body.recoveryCode(), request);
    }

    @PostMapping("/replacement/confirm")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EnrollmentConfirmResponse> confirmReplacement(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReplacementConfirmRequest body, HttpServletRequest request) {
        var result = mfaService.confirmReplacement(Long.parseLong(jwt.getSubject()), sessionId(jwt), UUID.fromString(body.challengeId()), body.code(), request);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, buildRefreshCookie(result.tokens().rawRefreshToken()).toString())
                .body(new EnrollmentConfirmResponse(new AuthDtos.TokenResponse(result.tokens().accessToken(), "Bearer", result.tokens().expiresInSeconds()), result.recoveryCodes()));
    }

    @PostMapping("/replacement/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public void cancelReplacement(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReplacementCancelRequest body, HttpServletRequest request) {
        mfaService.cancelReplacement(Long.parseLong(jwt.getSubject()), sessionId(jwt), UUID.fromString(body.challengeId()), request);
    }

    private UUID sessionId(Jwt jwt) {
        String sid = jwt.getClaimAsString("sid");
        if (sid == null) throw new org.springframework.security.access.AccessDeniedException("Session binding required.");
        return UUID.fromString(sid);
    }

    private ResponseCookie buildRefreshCookie(String rawToken) {
        return ResponseCookie.from(authProperties.cookie().name(), rawToken)
                .httpOnly(true)
                .secure(authProperties.cookie().secure())
                .sameSite(authProperties.cookie().sameSite())
                .path(authProperties.cookie().path())
                .maxAge(Math.min(authProperties.refresh().ttlSeconds(), 14400L))
                .build();
    }
}
