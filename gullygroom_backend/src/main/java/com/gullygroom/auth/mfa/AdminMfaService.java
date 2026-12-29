package com.gullygroom.auth.mfa;

import com.gullygroom.auth.AuditOutcome;
import com.gullygroom.auth.AuthAuditService;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.security.JwtTokenService;
import com.gullygroom.security.RedisRateLimiter;
import com.gullygroom.security.TrustedProxyIpResolver;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserRole;
import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.notification.GullyGroomEmailTemplates;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminMfaService {

    public static final long FRESH_MFA_WINDOW_SECONDS = 300L;
    private static final int RECOVERY_CODE_COUNT = 8;
    private static final String RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final AdminMfaCredentialRepository credentialRepository;
    private final AdminMfaRecoveryCodeRepository recoveryCodeRepository;
    private final AdminAllowlistRepository allowlistRepository;
    private final UserAccountRepository userAccountRepository;
    private final TotpService totpService;
    private final PasswordEncoder passwordEncoder;
    private final RefreshSessionService refreshSessionService;
    private final RedisRateLimiter rateLimiter;
    private final TrustedProxyIpResolver ipResolver;
    private final AuthAuditService auditService;
    private final Clock clock;
    private final AdminMfaReplacementChallengeRepository replacementRepository;
    private final EmailSender emailSender;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public AdminMfaService(
            AdminMfaCredentialRepository credentialRepository,
            AdminMfaRecoveryCodeRepository recoveryCodeRepository,
            AdminAllowlistRepository allowlistRepository,
            UserAccountRepository userAccountRepository,
            TotpService totpService,
            PasswordEncoder passwordEncoder,
            RefreshSessionService refreshSessionService,
            RedisRateLimiter rateLimiter,
            TrustedProxyIpResolver ipResolver,
            AuthAuditService auditService,
            Clock clock,
            AdminMfaReplacementChallengeRepository replacementRepository,
            EmailSender emailSender
    ) {
        this.credentialRepository = credentialRepository;
        this.recoveryCodeRepository = recoveryCodeRepository;
        this.allowlistRepository = allowlistRepository;
        this.userAccountRepository = userAccountRepository;
        this.totpService = totpService;
        this.passwordEncoder = passwordEncoder;
        this.refreshSessionService = refreshSessionService;
        this.rateLimiter = rateLimiter;
        this.ipResolver = ipResolver;
        this.auditService = auditService;
        this.clock = clock;
        this.replacementRepository = replacementRepository;
        this.emailSender = emailSender;
    }

    /** Compatibility constructor for focused unit tests that do not exercise replacement. */
    public AdminMfaService(
            AdminMfaCredentialRepository credentialRepository,
            AdminMfaRecoveryCodeRepository recoveryCodeRepository,
            AdminAllowlistRepository allowlistRepository,
            UserAccountRepository userAccountRepository,
            TotpService totpService,
            PasswordEncoder passwordEncoder,
            RefreshSessionService refreshSessionService,
            RedisRateLimiter rateLimiter,
            TrustedProxyIpResolver ipResolver,
            AuthAuditService auditService,
            Clock clock
    ) {
        this(credentialRepository, recoveryCodeRepository, allowlistRepository, userAccountRepository, totpService,
                passwordEncoder, refreshSessionService, rateLimiter, ipResolver, auditService, clock, null, null);
    }

    public record MfaStatus(boolean enrolled, boolean allowlisted, int remainingRecoveryCodes) {
    }

    public record EnrollmentSetup(String secret, String otpauthUri) {
    }

    public record EnrollmentResult(RefreshSessionService.IssuedTokens tokens, List<String> recoveryCodes) {
    }

    public record ReplacementStart(UUID challengeId, String secret, String otpauthUri, Instant expiresAt) {}

    @Transactional
    public ReplacementStart startReplacement(Long userId, UUID sessionId, String password, String currentCode,
                                             String recoveryCode, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkDualLimit("admin-mfa-replacement", ip, String.valueOf(userId));
        UserAccount admin = requireAllowlistedAdmin(userId);
        if (sessionId == null || !passwordEncoder.matches(password == null ? "" : password, admin.getPasswordHash()))
            throw new BadCredentialsException("Current credentials are invalid.");
        AdminMfaCredential current = credentialRepository.findByUserIdForUpdate(userId)
                .filter(AdminMfaCredential::isEnabled)
                .orElseThrow(() -> new IllegalStateException("Administrator MFA is not enrolled."));
        boolean currentTotp = currentCode != null && !currentCode.isBlank();
        String recoveryHash = null;
        if (currentTotp) {
            String secret = totpService.decryptSecret(current.getEncryptedSecret());
            long step = totpService.verifyCode(secret, currentCode, clock.instant(), current.getLastUsedStep());
            if (step < 0)
                throw new BadCredentialsException("Current authenticator code is invalid.");
            current.setLastUsedStep(step);
            current.setUpdatedAt(clock.instant());
            credentialRepository.save(current);
        } else {
            String normalized = recoveryCode == null ? "" : recoveryCode.trim().toUpperCase();
            for (AdminMfaRecoveryCode candidate : recoveryCodeRepository.findByUserIdAndUsedAtIsNull(userId)) {
                if (passwordEncoder.matches(normalized, candidate.getCodeHash())) { recoveryHash = candidate.getCodeHash(); break; }
            }
            if (recoveryHash == null) throw new BadCredentialsException("Recovery authorization is invalid.");
        }
        replacementRepository.deleteByUserIdAndConsumedAtIsNull(userId);
        String secret = totpService.generateSecret();
        Instant expires = clock.instant().plusSeconds(300);
        AdminMfaReplacementChallenge challenge = new AdminMfaReplacementChallenge();
        challenge.setId(UUID.randomUUID()); challenge.setUserId(userId); challenge.setSessionId(sessionId);
        challenge.setPendingEncryptedSecret(totpService.encryptSecret(secret));
        challenge.setRecoveryCodeHash(recoveryHash); challenge.setCredentialVersion(current.getUpdatedAt().toEpochMilli());
        challenge.setExpiresAt(expires); challenge.setCreatedAt(clock.instant());
        replacementRepository.save(challenge);
        auditService.record(userId, recoveryHash == null ? "ADMIN_MFA_REPLACEMENT_STARTED" : "ADMIN_MFA_RECOVERY_REPLACEMENT_STARTED", AuditOutcome.SUCCESS, admin.getEmail(), request, null);
        return new ReplacementStart(challenge.getId(), secret, totpService.buildOtpAuthUri("GullyGroom", admin.getEmail(), secret), expires);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public EnrollmentResult confirmReplacement(Long userId, UUID sessionId, UUID challengeId, String code, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkDualLimit("admin-mfa-replacement", ip, String.valueOf(userId));
        AdminMfaReplacementChallenge challenge = replacementRepository.findForUpdate(challengeId)
                .orElseThrow(() -> new BadCredentialsException("Replacement challenge is invalid."));
        if (!userId.equals(challenge.getUserId()) || !sessionId.equals(challenge.getSessionId()) || challenge.getConsumedAt()!=null || challenge.getExpiresAt().isBefore(clock.instant()))
            throw new BadCredentialsException("Replacement challenge is invalid or expired.");
        if (challenge.getAttempts() >= 5) throw new BadCredentialsException("Replacement challenge is locked.");
        challenge.setAttempts(challenge.getAttempts()+1);
        String secret = totpService.decryptSecret(challenge.getPendingEncryptedSecret());
        if (totpService.verifyCode(secret, code, clock.instant(), -1L) < 0) {
            replacementRepository.save(challenge);
            auditService.record(userId, "ADMIN_MFA_REPLACEMENT_CONFIRM_FAILED", AuditOutcome.FAILURE, null, request, null);
            throw new BadCredentialsException("New authenticator code is invalid.");
        }
        UserAccount admin = requireAllowlistedAdmin(userId);
        AdminMfaCredential credential = credentialRepository.findByUserIdForUpdate(userId).orElseThrow();
        if (credential.getUpdatedAt().toEpochMilli() != challenge.getCredentialVersion()) throw new BadCredentialsException("MFA credentials changed; restart replacement.");
        if (challenge.getRecoveryCodeHash()!=null) {
            AdminMfaRecoveryCode match = recoveryCodeRepository.findByUserIdAndUsedAtIsNull(userId).stream().filter(c -> c.getCodeHash().equals(challenge.getRecoveryCodeHash())).findFirst().orElseThrow(() -> new BadCredentialsException("Recovery authorization is no longer valid."));
            if (recoveryCodeRepository.markUsedAtomically(match.getId(), clock.instant()) != 1) throw new BadCredentialsException("Recovery authorization is no longer valid.");
        }
        credential.setEncryptedSecret(challenge.getPendingEncryptedSecret()); credential.setLastUsedStep(-1L); credential.setUpdatedAt(clock.instant()); credentialRepository.save(credential);
        List<String> codes = generateAndStoreRecoveryCodes(userId, clock.instant());
        challenge.setConsumedAt(clock.instant()); replacementRepository.save(challenge);
        refreshSessionService.revokeAllForUser(userId, "MFA_REPLACED");
        RefreshSessionService.IssuedTokens tokens = refreshSessionService.createMfaVerifiedSession(admin, request, clock.instant());
        auditService.record(userId, "ADMIN_MFA_REPLACEMENT_CONFIRMED", AuditOutcome.SUCCESS, admin.getEmail(), request, null);
        sendReplacementNotificationSafely(admin.getEmail());
        return new EnrollmentResult(tokens, codes);
    }

    private void sendReplacementNotificationSafely(String email) {
        if (emailSender == null) return;
        try {
            emailSender.send(GullyGroomEmailTemplates.message(email,
                    "GullyGroom authenticator replaced", "Authenticator replaced",
                    "Your GullyGroom administrator authenticator was replaced. If this was not you, contact support immediately.",
                    null, null));
        } catch (RuntimeException ignored) {
            // Credential replacement and session revocation remain authoritative if delivery fails.
        }
    }

    @Transactional
    public void cancelReplacement(Long userId, UUID sessionId, UUID challengeId, HttpServletRequest request) {
        AdminMfaReplacementChallenge challenge = replacementRepository.findForUpdate(challengeId).orElseThrow();
        if (!userId.equals(challenge.getUserId()) || !sessionId.equals(challenge.getSessionId())) throw new AccessDeniedException("Replacement challenge access denied.");
        challenge.setConsumedAt(clock.instant()); replacementRepository.save(challenge);
        auditService.record(userId, "ADMIN_MFA_REPLACEMENT_CANCELLED", AuditOutcome.SUCCESS, null, request, null);
    }

    @Transactional(readOnly = true)
    public MfaStatus getStatus(Long userId) {
        UserAccount admin = requireAdminAccount(userId);
        boolean allowlisted = isAllowlisted(admin.getEmail());
        boolean enrolled = credentialRepository.findById(userId)
                .map(AdminMfaCredential::isEnabled)
                .orElse(false);
        int remainingCodes = recoveryCodeRepository.findByUserIdAndUsedAtIsNull(userId).size();
        return new MfaStatus(enrolled, allowlisted, remainingCodes);
    }

    @Transactional
    public EnrollmentSetup startEnrollment(Long userId, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkDualLimit("admin-mfa", ip, String.valueOf(userId));

        UserAccount admin = userAccountRepository.findByIdForMfaUpdate(userId)
                .orElseThrow(() -> new AccessDeniedException("Account not found."));

        if (admin.getRole() != UserRole.ADMIN
                || !admin.isEligibleForAuthentication()
                || !isAllowlisted(admin.getEmail())) {
            throw new AccessDeniedException("Administrator access denied.");
        }

        AdminMfaCredential existing = credentialRepository.findByUserIdForUpdate(userId).orElse(null);
        if (existing != null && existing.isEnabled()) {
            throw new IllegalStateException("Administrator MFA is already enrolled.");
        }

        String secret = totpService.generateSecret();
        AdminMfaCredential cred = existing != null ? existing : new AdminMfaCredential();
        cred.setUserId(userId);
        cred.setEncryptedSecret(totpService.encryptSecret(secret));
        cred.setEnabled(false);
        cred.setLastUsedStep(-1L);
        cred.setUpdatedAt(clock.instant());
        credentialRepository.save(cred);

        auditService.record(userId, "ADMIN_MFA_ENROLL_STARTED", AuditOutcome.SUCCESS, admin.getEmail(), request, null);
        return new EnrollmentSetup(secret, totpService.buildOtpAuthUri("GullyGroom", admin.getEmail(), secret));
    }

    @Transactional
    public EnrollmentResult confirmEnrollment(Long userId, String code, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkDualLimit("admin-mfa", ip, String.valueOf(userId));

        UserAccount admin = requireAllowlistedAdmin(userId);
        AdminMfaCredential cred = credentialRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("MFA enrollment has not been started."));
        if (cred.isEnabled()) {
            throw new IllegalStateException("Administrator MFA is already enrolled.");
        }

        Instant now = clock.instant();
        String secret = totpService.decryptSecret(cred.getEncryptedSecret());
        long matchedStep = totpService.verifyCode(secret, code, now, cred.getLastUsedStep());
        if (matchedStep < 0) {
            auditService.recordDetached(userId, "ADMIN_MFA_ENROLL_CONFIRM", AuditOutcome.FAILURE,
                    admin.getEmail(), request, "Invalid TOTP code");
            throw new BadCredentialsException("Invalid authenticator code.");
        }

        cred.setEnabled(true);
        cred.setEnrolledAt(now);
        cred.setLastUsedStep(matchedStep);
        cred.setUpdatedAt(now);
        credentialRepository.save(cred);

        List<String> rawCodes = generateAndStoreRecoveryCodes(userId, now);
        RefreshSessionService.IssuedTokens tokens = refreshSessionService.createMfaVerifiedSession(admin, request, now);
        auditService.record(userId, "ADMIN_MFA_ENROLLED", AuditOutcome.SUCCESS, admin.getEmail(), request, null);
        return new EnrollmentResult(tokens, rawCodes);
    }

    @Transactional
    public RefreshSessionService.IssuedTokens verifyTotp(Long userId, String code, HttpServletRequest request) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkDualLimit("admin-mfa", ip, String.valueOf(userId));

        UserAccount admin = requireAllowlistedAdmin(userId);
        AdminMfaCredential cred = credentialRepository.findByUserIdForUpdate(userId)
                .filter(AdminMfaCredential::isEnabled)
                .orElseThrow(() -> new IllegalStateException("Administrator MFA is not enrolled."));

        Instant now = clock.instant();
        String secret = totpService.decryptSecret(cred.getEncryptedSecret());
        long matchedStep = totpService.verifyCode(secret, code, now, cred.getLastUsedStep());
        if (matchedStep < 0) {
            auditService.recordDetached(userId, "ADMIN_MFA_VERIFY", AuditOutcome.FAILURE,
                    admin.getEmail(), request, "Invalid or replayed TOTP code");
            throw new BadCredentialsException("Invalid or expired authenticator code.");
        }

        cred.setLastUsedStep(matchedStep);
        cred.setUpdatedAt(now);
        credentialRepository.save(cred);

        RefreshSessionService.IssuedTokens tokens = refreshSessionService.createMfaVerifiedSession(admin, request, now);
        auditService.record(userId, "ADMIN_MFA_VERIFIED", AuditOutcome.SUCCESS, admin.getEmail(), request, null);
        return tokens;
    }

    @Transactional
    public RefreshSessionService.IssuedTokens verifyRecoveryCode(
            Long userId,
            String rawRecoveryCode,
            HttpServletRequest request
    ) {
        String ip = ipResolver.resolveClientIp(request);
        rateLimiter.checkDualLimit("admin-mfa", ip, String.valueOf(userId));

        UserAccount admin = requireAllowlistedAdmin(userId);
        String normalized = rawRecoveryCode == null ? "" : rawRecoveryCode.trim().toUpperCase();
        List<AdminMfaRecoveryCode> unusedCodes = recoveryCodeRepository.findByUserIdAndUsedAtIsNull(userId);

        AdminMfaRecoveryCode matched = null;
        for (AdminMfaRecoveryCode candidate : unusedCodes) {
            if (passwordEncoder.matches(normalized, candidate.getCodeHash())) {
                matched = candidate;
                break;
            }
        }

        if (matched == null) {
            auditService.recordDetached(userId, "ADMIN_MFA_RECOVERY", AuditOutcome.FAILURE,
                    admin.getEmail(), request, "Invalid recovery code");
            throw new BadCredentialsException("Invalid or already used recovery code.");
        }

        Instant now = clock.instant();
        int updated = recoveryCodeRepository.markUsedAtomically(matched.getId(), now);
        if (updated != 1) {
            auditService.recordDetached(userId, "ADMIN_MFA_RECOVERY", AuditOutcome.FAILURE,
                    admin.getEmail(), request, "Recovery code already used concurrently");
            throw new BadCredentialsException("Invalid or already used recovery code.");
        }
        refreshSessionService.revokeAllForUser(userId, "MFA_RECOVERY_USED");

        RefreshSessionService.IssuedTokens tokens = refreshSessionService.createMfaVerifiedSession(admin, request, now);
        auditService.record(userId, "ADMIN_MFA_RECOVERY_USED", AuditOutcome.SUCCESS, admin.getEmail(), request, null);
        return tokens;
    }

    @Transactional
    public RefreshSessionService.IssuedTokens reauthenticate(Long userId, String code, HttpServletRequest request) {
        RefreshSessionService.IssuedTokens tokens = verifyTotp(userId, code, request);
        auditService.record(userId, "ADMIN_MFA_REAUTH", AuditOutcome.SUCCESS, null, request, null);
        return tokens;
    }

    @Transactional
    public List<String> regenerateRecoveryCodes(Long userId, Jwt jwt, HttpServletRequest request) {
        requireFreshMfa(jwt);
        UserAccount admin = requireAllowlistedAdmin(userId);
        List<String> codes = generateAndStoreRecoveryCodes(userId, clock.instant());
        auditService.record(userId, "ADMIN_MFA_RECOVERY_REGENERATED", AuditOutcome.SUCCESS,
                admin.getEmail(), request, null);
        return codes;
    }

    public void requireFreshMfa(Jwt jwt) {
        if (jwt == null || !Boolean.TRUE.equals(jwt.getClaim(JwtTokenService.CLAIM_MFA_VERIFIED))) {
            throw new AccessDeniedException("Administrator MFA verification is required.");
        }
        Number authTimeMs = jwt.getClaim(JwtTokenService.CLAIM_MFA_AUTH_TIME);
        if (authTimeMs == null) {
            throw new AccessDeniedException("Fresh administrator MFA reauthentication is required.");
        }
        Instant authTime = Instant.ofEpochMilli(authTimeMs.longValue());
        Instant now = clock.instant();
        if (authTime.isAfter(now) ||
                now.isAfter(authTime.plusSeconds(FRESH_MFA_WINDOW_SECONDS))) {
            throw new AccessDeniedException("Fresh administrator MFA reauthentication is required.");
        }
    }

    private List<String> generateAndStoreRecoveryCodes(Long userId, Instant now) {
        recoveryCodeRepository.deleteByUserId(userId);
        List<String> rawCodes = new ArrayList<>(RECOVERY_CODE_COUNT);
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String code = randomRecoveryCode();
            rawCodes.add(code);
            AdminMfaRecoveryCode entity = new AdminMfaRecoveryCode();
            entity.setUserId(userId);
            entity.setCodeHash(passwordEncoder.encode(code));
            entity.setCreatedAt(now);
            recoveryCodeRepository.save(entity);
        }
        return rawCodes;
    }

    private String randomRecoveryCode() {
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(RECOVERY_ALPHABET.charAt(secureRandom.nextInt(RECOVERY_ALPHABET.length())));
        }
        return sb.toString();
    }

    private UserAccount requireAdminAccount(Long userId) {
        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new AccessDeniedException("Account not found."));
        if (user.getRole() != UserRole.ADMIN) {
            throw new AccessDeniedException("Administrator role required.");
        }
        if (user.getAccountStatus() != AccountStatus.ACTIVE || !user.isEmailVerified()) {
            throw new AccessDeniedException("Active verified administrator account required.");
        }
        return user;
    }

    private UserAccount requireAllowlistedAdmin(Long userId) {
        UserAccount admin = requireAdminAccount(userId);
        if (!isAllowlisted(admin.getEmail())) {
            throw new AccessDeniedException("Administrator email is not allowlisted.");
        }
        return admin;
    }

    private boolean isAllowlisted(String email) {

        return allowlistRepository.findByEmailIgnoreCaseAndActiveTrue(email).isPresent();
    }
}
