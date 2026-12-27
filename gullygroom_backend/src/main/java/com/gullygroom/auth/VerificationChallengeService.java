package com.gullygroom.auth;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.AuthProperties;
import com.gullygroom.notification.DeliveryResult;
import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.notification.SmsMessage;
import com.gullygroom.notification.SmsSender;
import com.gullygroom.security.TokenCryptoService;
import com.gullygroom.user.UserAccount;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages issuance and atomic single-use verification of purpose-bound OTP challenges.
 */
@Service
public class VerificationChallengeService {

    private static final Logger log = LoggerFactory.getLogger(VerificationChallengeService.class);

    private final VerificationChallengeRepository challengeRepository;
    private final TokenCryptoService tokenCryptoService;
    private final EmailSender emailSender;
    private final SmsSender smsSender;
    private final AuthProperties authProperties;
    private final Clock clock;

    public VerificationChallengeService(
            VerificationChallengeRepository challengeRepository,
            TokenCryptoService tokenCryptoService,
            EmailSender emailSender,
            SmsSender smsSender,
            AuthProperties authProperties,
            Clock clock
    ) {
        this.challengeRepository = challengeRepository;
        this.tokenCryptoService = tokenCryptoService;
        this.emailSender = emailSender;
        this.smsSender = smsSender;
        this.authProperties = authProperties;
        this.clock = clock;
    }

    @Transactional
    public void issueEmailOtp(UserAccount user) {
        Instant now = clock.instant();
        enforceCooldown(user.getId(), ChallengePurpose.EMAIL_VERIFICATION, now);
        challengeRepository.invalidateActiveChallenges(
                user.getId(), ChallengePurpose.EMAIL_VERIFICATION, now);

        UUID challengeId = UUID.randomUUID();
        String otp = tokenCryptoService.generateNumericOtp(6);
        String hmacHash = tokenCryptoService.hmacOtp(
                challengeId, ChallengePurpose.EMAIL_VERIFICATION, otp);

        VerificationChallenge challenge = new VerificationChallenge(
                challengeId,
                user.getId(),
                ChallengePurpose.EMAIL_VERIFICATION,
                user.getEmail(),
                hmacHash,
                authProperties.otp().maxAttempts(),
                now.plusSeconds(authProperties.otp().ttlSeconds()),
                now);
        challengeRepository.save(challenge);

        dispatchEmailOtp(user.getEmail(), otp);
    }

    @Transactional
    public void issueMobileOtp(UserAccount user, String mobileE164) {
        Instant now = clock.instant();
        enforceCooldown(user.getId(), ChallengePurpose.MOBILE_VERIFICATION, now);
        challengeRepository.invalidateActiveChallenges(
                user.getId(), ChallengePurpose.MOBILE_VERIFICATION, now);

        UUID challengeId = UUID.randomUUID();
        String otp = tokenCryptoService.generateNumericOtp(6);
        String hmacHash = tokenCryptoService.hmacOtp(
                challengeId, ChallengePurpose.MOBILE_VERIFICATION, otp);

        VerificationChallenge challenge = new VerificationChallenge(
                challengeId,
                user.getId(),
                ChallengePurpose.MOBILE_VERIFICATION,
                mobileE164,
                hmacHash,
                authProperties.otp().maxAttempts(),
                now.plusSeconds(authProperties.otp().ttlSeconds()),
                now);
        challengeRepository.save(challenge);

        try {
            dispatchSmsOtp(mobileE164, otp);
        } catch (RuntimeException ex) {
            challengeRepository.invalidateActiveChallenges(
                    user.getId(), ChallengePurpose.MOBILE_VERIFICATION, now);
            throw ex;
        }
    }

    /**
     * Atomically verifies an OTP under pessimistic row locking.
     * {@code noRollbackFor = BusinessRuleException.class} ensures failed attempt increments
     * are durably persisted even when throwing an invalid-OTP error.
     */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public void verifyOtp(
            Long userId,
            ChallengePurpose purpose,
            String expectedTarget,
            String submittedOtp
    ) {
        Instant now = clock.instant();
        VerificationChallenge challenge = challengeRepository
                .findFirstByUserIdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNullOrderByCreatedAtDesc(
                        userId, purpose)
                .orElseThrow(() -> new BusinessRuleException(
                        "Verification code is invalid or expired."));

        if (!challenge.getTargetIdentifier().equals(expectedTarget)) {
            throw new BusinessRuleException("Verification code is invalid or expired.");
        }
        if (challenge.isExpired(now)) {
            throw new BusinessRuleException("Verification code has expired. Request a new one.");
        }
        if (challenge.isAttemptsExhausted()) {
            throw new BusinessRuleException(
                    "Maximum verification attempts exceeded. Request a new code.");
        }

        String candidateHmac = tokenCryptoService.hmacOtp(challenge.getId(), purpose, submittedOtp);
        if (!tokenCryptoService.constantTimeEquals(challenge.getOtpHmacHash(), candidateHmac)) {
            challenge.incrementAttempts(now);
            challengeRepository.saveAndFlush(challenge);
            throw new BusinessRuleException("Verification code is invalid or expired.");
        }

        challenge.markConsumed(now);
        challengeRepository.saveAndFlush(challenge);
    }

    private void enforceCooldown(Long userId, ChallengePurpose purpose, Instant now) {
        Optional<VerificationChallenge> latestOpt = challengeRepository
                .findFirstByUserIdAndPurposeOrderByCreatedAtDesc(userId, purpose);
        if (latestOpt.isPresent()) {
            VerificationChallenge latest = latestOpt.get();
            Instant nextAllowed = latest.getCreatedAt()
                    .plusSeconds(authProperties.otp().resendCooldownSeconds());
            if (now.isBefore(nextAllowed) && latest.getConsumedAt() == null) {
                long waitSeconds = Math.max(1L, Duration.between(now, nextAllowed).toSeconds());
                throw new RateLimitExceededException(
                        waitSeconds,
                        "Please wait " + waitSeconds + " seconds before requesting another code.");
            }
        }
    }

    private void dispatchEmailOtp(String email, String otp) {
        long ttlMinutes = Math.max(1L, authProperties.otp().ttlSeconds() / 60L);
        String text = "Your GullyGroom verification code is " + otp
                + ". It expires in " + ttlMinutes + " minutes. Do not share this code.";
        String html = "<p>Your GullyGroom verification code is <strong>" + otp + "</strong>.</p>"
                + "<p>It expires in " + ttlMinutes + " minutes.</p>";

        try {
            DeliveryResult result = emailSender.send(
                    new EmailMessage(email, "Verify your GullyGroom email", html, text));
            if (result == null || !result.accepted()) {
                throw new ServiceUnavailableException("Unable to deliver verification email.");
            }
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Email provider failed while sending verification OTP [exceptionType={}]", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Unable to deliver verification email.");
        }
    }

    private void dispatchSmsOtp(String mobileE164, String otp) {
        long ttlMinutes = Math.max(1L, authProperties.otp().ttlSeconds() / 60L);
        String fallbackText = "Your GullyGroom mobile verification code is " + otp
                + ". Valid for " + ttlMinutes + " minutes.";
        try {
            DeliveryResult result = smsSender.send(new SmsMessage(
                    mobileE164,
                    "MOBILE_VERIFICATION_OTP",
                    Map.of("otp", otp, "ttlMinutes", String.valueOf(ttlMinutes)),
                    fallbackText));
            if (result == null || !result.accepted()) {
                throw new ServiceUnavailableException("Unable to deliver SMS verification code.");
            }
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("SMS provider failed while sending verification OTP [exceptionType={}]", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Unable to deliver SMS verification code.");
        }
    }
}
