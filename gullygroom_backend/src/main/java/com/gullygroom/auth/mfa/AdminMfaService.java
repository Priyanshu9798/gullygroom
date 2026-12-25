package com.gullygroom.auth.mfa;

import com.gullygroom.auth.AuditOutcome;
import com.gullygroom.auth.AuthAuditService;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.security.JwtTokenService;
import com.gullygroom.security.RedisRateLimiter;
import com.gullygroom.security.TrustedProxyIpResolver;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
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
    private final SecureRandom secureRandom = new SecureRandom();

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
    }

    public record MfaStatus(boolean enrolled, boolean allowlisted, int remainingRecoveryCodes) {
    }

    public record EnrollmentSetup(String secret, String otpauthUri) {
    }

    public record EnrollmentResult(RefreshSessionService.IssuedTokens tokens, List<String> recoveryCodes) {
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
        UserAccount admin = requireAllowlistedAdmin(userId);
        AdminMfaCredential existing = credentialRepository.findById(userId).orElse(null);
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
        AdminMfaCredential cred = credentialRepository.findById(userId)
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
        if (clock.instant().isAfter(authTime.plusSeconds(FRESH_MFA_WINDOW_SECONDS))) {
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
        if (allowlistRepository.count() == 0) {
            return true;
        }
        return allowlistRepository.findByEmailIgnoreCaseAndActiveTrue(email).isPresent();
    }
}
