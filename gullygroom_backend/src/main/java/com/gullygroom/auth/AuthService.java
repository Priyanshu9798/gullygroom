package com.gullygroom.auth;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ConflictException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.AuthProperties;
import com.gullygroom.notification.DeliveryResult;
import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.notification.SmsLimitService;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.security.RedisRateLimiter;
import com.gullygroom.security.TokenCryptoService;
import com.gullygroom.security.TrustedProxyIpResolver;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.IdentifierNormalizer;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserProfile;
import com.gullygroom.user.UserProfileRepository;
import com.gullygroom.user.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core authentication orchestrator for registration, email/mobile verification,
 * password login, refresh rotation, logout, password recovery, and staff invitations.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserAccountRepository userAccountRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final StaffInvitationRepository staffInvitationRepository;
    private final PasswordPolicyService passwordPolicyService;
    private final VerificationChallengeService challengeService;
    private final RefreshSessionService refreshSessionService;
    private final TokenCryptoService tokenCryptoService;
    private final AuthenticationManager authenticationManager;
    private final RedisRateLimiter rateLimiter;
    private final TrustedProxyIpResolver ipResolver;
    private final AuthAuditService auditService;
    private final EmailSender emailSender;
    private final SmsLimitService smsLimitService;
    private final AuthProperties authProperties;
    private final Clock clock;

    public AuthService(
            UserAccountRepository userAccountRepository,
            UserProfileRepository userProfileRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            StaffInvitationRepository staffInvitationRepository,
            PasswordPolicyService passwordPolicyService,
            VerificationChallengeService challengeService,
            RefreshSessionService refreshSessionService,
            TokenCryptoService tokenCryptoService,
            AuthenticationManager authenticationManager,
            RedisRateLimiter rateLimiter,
            TrustedProxyIpResolver ipResolver,
            AuthAuditService auditService,
            EmailSender emailSender,
            SmsLimitService smsLimitService,
            AuthProperties authProperties,
            Clock clock
    ) {
        this.userAccountRepository = userAccountRepository;
        this.userProfileRepository = userProfileRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.staffInvitationRepository = staffInvitationRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.challengeService = challengeService;
        this.refreshSessionService = refreshSessionService;
        this.tokenCryptoService = tokenCryptoService;
        this.authenticationManager = authenticationManager;
        this.rateLimiter = rateLimiter;
        this.ipResolver = ipResolver;
        this.auditService = auditService;
        this.emailSender = emailSender;
        this.smsLimitService = smsLimitService;
        this.authProperties = authProperties;
        this.clock = clock;
    }

    @Transactional
    public UserAccount register(
            String fullName,
            String rawEmail,
            String rawPassword,
            String rawMobile,
            UserRole requestedRole,
            boolean termsAccepted,
            HttpServletRequest request
    ) {
        String ip = ipResolver.resolveClientIp(request);
        String email = IdentifierNormalizer.normalizeEmail(rawEmail);
        rateLimiter.checkDualLimit("register", ip, email);

        if (requestedRole == null || !requestedRole.isPubliclyRegistrable()) {
            auditService.recordDetached(null, "REGISTER_ROLE_REJECTED", AuditOutcome.BLOCKED,
                    email, request, "Role=" + requestedRole);
            throw new AccessDeniedException(
                    "Public registration is permitted only for CUSTOMER, STAFF and OWNER roles.");
        }
        if (!termsAccepted) {
            throw new BusinessRuleException("You must accept the terms of service to register.");
        }

        String mobileE164 = IdentifierNormalizer.normalizeOptionalMobileToE164(rawMobile);
        if (mobileE164 != null && userAccountRepository.existsByMobileE164AndMobileVerifiedTrue(mobileE164)) {
            throw new ConflictException("Registration could not be completed with the provided details.");
        }
        if (userAccountRepository.existsByEmail(email)) {
            throw new ConflictException("Registration could not be completed with the provided details.");
        }

        String passwordHash = passwordPolicyService.hashPassword(rawPassword);
        Instant now = clock.instant();

        UserAccount account = new UserAccount(
                email,
                mobileE164,
                passwordHash,
                requestedRole,
                AccountStatus.PENDING_VERIFICATION,
                false,
                null,
                now,
                now);

        try {
            account = userAccountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Registration could not be completed with the provided details.");
        }

        userProfileRepository.save(new UserProfile(account.getId(), fullName.trim()));
        challengeService.issueEmailOtp(account);

        auditService.record(account.getId(), "REGISTER", AuditOutcome.SUCCESS,
                email, request, "Role=" + requestedRole);
        return account;
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public void verifyEmail(String rawEmail, String otp, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        String email = IdentifierNormalizer.normalizeEmail(rawEmail);
        rateLimiter.checkLimit("email-otp-verify", ip + ":" + email);

        UserAccount account = userAccountRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessRuleException("Verification code is invalid or expired."));

        challengeService.verifyOtp(account.getId(), ChallengePurpose.EMAIL_VERIFICATION, email, otp);

        account.markEmailVerified(clock.instant());
        userAccountRepository.save(account);
        auditService.record(account.getId(), "EMAIL_VERIFICATION", AuditOutcome.SUCCESS,
                email, request, "Status=" + account.getAccountStatus());
    }

    @Transactional
    public void resendEmailOtp(String rawEmail, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        String email = IdentifierNormalizer.normalizeEmail(rawEmail);
        rateLimiter.checkLimit("email-otp-send", ip + ":" + email);

        userAccountRepository.findByEmail(email).ifPresent(account -> {
            if (!account.isEmailVerified()
                    && account.getAccountStatus() != AccountStatus.BANNED
                    && account.getAccountStatus() != AccountStatus.DELETED) {
                challengeService.issueEmailOtp(account);
                auditService.record(account.getId(), "EMAIL_OTP_RESEND", AuditOutcome.SUCCESS,
                        email, request, null);
            }
        });
    }

    @Transactional
    public RefreshSessionService.IssuedTokens login(
            String rawIdentifier,
            String rawPassword,
            HttpServletRequest request
    ) {
        String ip = ipResolver.resolveClientIp(request);
        String normalizedRateKey = normalizeRateKey(rawIdentifier);
        rateLimiter.checkDualLimit("login", ip, normalizedRateKey);

        if (rawPassword == null || rawPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                > PasswordPolicyService.MAX_BCRYPT_BYTES) {
            auditService.recordDetached(null, "LOGIN", AuditOutcome.FAILURE, rawIdentifier, request, "Oversized password");
            throw new BadCredentialsException("Invalid credentials or account not eligible for sign-in.");
        }

        Authentication auth;
        try {
            auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(rawIdentifier, rawPassword));
        } catch (AuthenticationException ex) {
            auditService.recordDetached(null, "LOGIN", AuditOutcome.FAILURE,
                    rawIdentifier, request, ex.getClass().getSimpleName());
            throw new BadCredentialsException("Invalid credentials or account not eligible for sign-in.");
        }

        Long userId = Long.parseLong(auth.getName());
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials or account not eligible for sign-in."));

        if (!account.isEligibleForAuthentication()) {
            auditService.record(account.getId(), "LOGIN", AuditOutcome.BLOCKED,
                    rawIdentifier, request, "Status=" + account.getAccountStatus());
            throw new BadCredentialsException("Invalid credentials or account not eligible for sign-in.");
        }

        account.recordLogin(clock.instant());
        userAccountRepository.save(account);

        RefreshSessionService.IssuedTokens tokens = refreshSessionService.createInitialSession(account, request);
        auditService.record(account.getId(), "LOGIN", AuditOutcome.SUCCESS,
                rawIdentifier, request, "Session=" + tokens.session().getId());
        return tokens;
    }

    public RefreshSessionService.IssuedTokens refresh(String rawRefreshToken, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkLimit("refresh", ip);
        return refreshSessionService.rotateSession(rawRefreshToken, request);
    }

    public void logout(String rawRefreshToken, HttpServletRequest request) {
        refreshSessionService.revokeByRawToken(rawRefreshToken, "USER_LOGOUT");
        auditService.record(null, "LOGOUT", AuditOutcome.SUCCESS, null, request, null);
    }

    public void logoutAll(Long userId, HttpServletRequest request) {
        int count = refreshSessionService.revokeAllForUser(userId, "USER_LOGOUT_ALL");
        auditService.record(userId, "LOGOUT_ALL", AuditOutcome.SUCCESS, null, request, "Revoked=" + count);
    }

    @Transactional
    public void forgotPassword(String rawEmail, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        String email = IdentifierNormalizer.normalizeEmail(rawEmail);
        rateLimiter.checkLimit("forgot-password", ip + ":" + email);

        userAccountRepository.findByEmail(email).ifPresent(account -> {
            if (account.isEligibleForAuthentication()) {
                Instant now = clock.instant();
                passwordResetTokenRepository.invalidateActiveTokens(account.getId(), now);

                String rawToken = tokenCryptoService.generateOpaqueToken();
                String tokenHash = tokenCryptoService.sha256Hex(rawToken);
                PasswordResetToken resetToken = new PasswordResetToken(
                        UUID.randomUUID(),
                        account.getId(),
                        tokenHash,
                        now.plusSeconds(authProperties.passwordReset().ttlSeconds()),
                        now);
                passwordResetTokenRepository.save(resetToken);

                dispatchPasswordResetEmail(account.getEmail(), rawToken);
                auditService.record(account.getId(), "PASSWORD_RESET_REQUESTED", AuditOutcome.SUCCESS,
                        email, request, null);
            }
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, HttpServletRequest request) {
        passwordPolicyService.validatePasswordFormat(newPassword);
        String tokenHash = tokenCryptoService.sha256Hex(rawToken);
        Instant now = clock.instant();

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new BusinessRuleException("Password reset token is invalid or expired."));

        if (!resetToken.isUsable(now)) {
            throw new BusinessRuleException("Password reset token is invalid or expired.");
        }

        UserAccount account = userAccountRepository.findById(resetToken.getUserId())
                .orElseThrow(() -> new BusinessRuleException("Password reset token is invalid or expired."));

        if (account.getAccountStatus() == AccountStatus.BANNED
                || account.getAccountStatus() == AccountStatus.DELETED) {
            throw new BusinessRuleException("Account is not eligible for password reset.");
        }

        account.changePassword(passwordPolicyService.hashPassword(newPassword), now);
        userAccountRepository.save(account);

        resetToken.markConsumed(now);
        passwordResetTokenRepository.save(resetToken);

        refreshSessionService.revokeAllForUser(account.getId(), "PASSWORD_RESET");
        notifyPasswordChanged(account.getEmail());
        auditService.record(account.getId(), "PASSWORD_RESET_COMPLETED", AuditOutcome.SUCCESS,
                account.getEmail(), request, null);
    }

    @Transactional
    public void sendMobileOtp(
            Long userId,
            String rawMobile,
            String currentPassword,
            HttpServletRequest request
    ) {
        String ip = ipResolver.resolveClientIp(request);
        String mobileE164 = IdentifierNormalizer.normalizeRequiredMobileToE164(rawMobile);
        rateLimiter.checkSmsSendLimits(ip, String.valueOf(userId), mobileE164);

        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessRuleException("Account not found."));

        // Sensitive mobile number change requires actual password reauthentication
        if (account.isMobileVerified() && !mobileE164.equals(account.getMobileE164())) {
            if (!passwordPolicyService.matches(currentPassword, account.getPasswordHash())) {
                throw new BusinessRuleException(
                        "Current password reauthentication is required to change a verified mobile number.");
            }
        }

        userAccountRepository.findByMobileE164AndMobileVerifiedTrue(mobileE164)
                .ifPresent(existingOwner -> {
                    if (!existingOwner.getId().equals(userId)) {
                        throw new ConflictException(
                                "This mobile number is already verified on another account.");
                    }
                });

        account.stageUnverifiedMobile(mobileE164);
        userAccountRepository.save(account);

        smsLimitService.reserveSend();
        challengeService.issueMobileOtp(account, mobileE164);
        auditService.record(userId, "MOBILE_OTP_SENT", AuditOutcome.SUCCESS,
                mobileE164, request, null);
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public void verifyMobileOtp(
            Long userId,
            String rawMobile,
            String otp,
            HttpServletRequest request
    ) {
        String ip = ipResolver.resolveClientIp(request);
        String mobileE164 = IdentifierNormalizer.normalizeRequiredMobileToE164(rawMobile);
        rateLimiter.checkSmsVerifyLimits(ip, String.valueOf(userId), mobileE164);

        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessRuleException("Account not found."));

        userAccountRepository.findByMobileE164AndMobileVerifiedTrue(mobileE164)
                .ifPresent(existingOwner -> {
                    if (!existingOwner.getId().equals(userId)) {
                        throw new ConflictException(
                                "This mobile number is already verified on another account.");
                    }
                });

        challengeService.verifyOtp(userId, ChallengePurpose.MOBILE_VERIFICATION, mobileE164, otp);
        account.markMobileVerified(mobileE164, clock.instant());
        userAccountRepository.save(account);
        auditService.record(userId, "MOBILE_VERIFIED", AuditOutcome.SUCCESS,
                mobileE164, request, null);
    }

    @Transactional
    public UserAccount acceptStaffInvitation(
            String rawInvitationToken,
            String fullName,
            String rawPassword,
            HttpServletRequest request
    ) {
        String tokenHash = tokenCryptoService.sha256Hex(rawInvitationToken);
        Instant now = clock.instant();

        StaffInvitation invitation = staffInvitationRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new BusinessRuleException("Staff invitation is invalid or expired."));

        if (!invitation.isRedeemable(now)) {
            throw new BusinessRuleException("Staff invitation is invalid or expired.");
        }

        if (userAccountRepository.existsByEmail(invitation.getEmail())) {
            throw new ConflictException("An account already exists for this invited email.");
        }

        String hash = passwordPolicyService.hashPassword(rawPassword);
        UserAccount staffAccount = new UserAccount(
                invitation.getEmail(),
                null,
                hash,
                UserRole.STAFF,
                AccountStatus.ACTIVE,
                true,
                now,
                now,
                now);
        staffAccount = userAccountRepository.saveAndFlush(staffAccount);
        userProfileRepository.save(new UserProfile(staffAccount.getId(), fullName.trim()));

        invitation.markAccepted(staffAccount.getId(), now);
        staffInvitationRepository.save(invitation);

        auditService.record(staffAccount.getId(), "STAFF_INVITATION_ACCEPTED", AuditOutcome.SUCCESS,
                invitation.getEmail(), request, "Invitation=" + invitation.getId());
        return staffAccount;
    }

    private String normalizeRateKey(String rawIdentifier) {
        if (IdentifierNormalizer.looksLikeEmail(rawIdentifier)) {
            return IdentifierNormalizer.normalizeEmail(rawIdentifier);
        }
        try {
            return IdentifierNormalizer.normalizeRequiredMobileToE164(rawIdentifier);
        } catch (RuntimeException ex) {
            return "invalid";
        }
    }

    private void dispatchPasswordResetEmail(String email, String rawToken) {
        long ttlMinutes = Math.max(1L, authProperties.passwordReset().ttlSeconds() / 60L);
        String text = "Use this reset token to set a new GullyGroom password: " + rawToken
                + " (valid for " + ttlMinutes + " minutes).";
        String html = "<p>Use this reset token to set a new GullyGroom password:</p>"
                + "<p><code>" + rawToken + "</code></p>"
                + "<p>Valid for " + ttlMinutes + " minutes.</p>";
        try {
            DeliveryResult result = emailSender.send(
                    new EmailMessage(email, "Reset your GullyGroom password", html, text));
            if (result == null || !result.accepted()) {
                throw new ServiceUnavailableException("Unable to deliver password reset email.");
            }
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Email provider failed while sending password reset email [exceptionType={}]", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Unable to deliver password reset email.");
        }
    }

    private void notifyPasswordChanged(String email) {
        String text = "Your GullyGroom password was recently changed. If this was not you, contact support immediately.";
        String html = "<p>" + text + "</p>";
        try {
            emailSender.send(new EmailMessage(email, "Your GullyGroom password was changed", html, text));
        } catch (RuntimeException ex) {
            log.warn("Non-fatal failure sending password change confirmation email [exceptionType={}]", ex.getClass().getSimpleName());
        }
    }
}
