package com.gullygroom.user;

import com.gullygroom.auth.AuditOutcome;
import com.gullygroom.auth.AuthAuditService;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ResourceNotFoundException;
import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.security.PasswordPolicyService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages authenticated user profile queries, profile updates, password changes,
 * and administrative account status transitions.
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    public record UserProfileView(UserAccount account, UserProfile profile) {
    }

    private final UserAccountRepository userAccountRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordPolicyService passwordPolicyService;
    private final RefreshSessionService refreshSessionService;
    private final AuthAuditService auditService;
    private final EmailSender emailSender;
    private final Clock clock;

    public UserService(
            UserAccountRepository userAccountRepository,
            UserProfileRepository userProfileRepository,
            PasswordPolicyService passwordPolicyService,
            RefreshSessionService refreshSessionService,
            AuthAuditService auditService,
            EmailSender emailSender,
            Clock clock
    ) {
        this.userAccountRepository = userAccountRepository;
        this.userProfileRepository = userProfileRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.refreshSessionService = refreshSessionService;
        this.auditService = auditService;
        this.emailSender = emailSender;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserProfileView getCurrentUser(Long userId) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User profile not found."));
        return new UserProfileView(account, profile);
    }

    @Transactional
    public UserProfileView updateProfile(
            Long userId,
            String fullName,
            ReminderChannel reminderChannel,
            Integer reminderLeadMinutes
    ) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User profile not found."));

        if ((reminderChannel == ReminderChannel.SMS || reminderChannel == ReminderChannel.BOTH)
                && !account.isMobileVerified()) {
            throw new BusinessRuleException(
                    "Verify your mobile number before enabling SMS reminders.");
        }

        profile.updateProfile(fullName, reminderChannel, reminderLeadMinutes);
        userProfileRepository.save(profile);
        return new UserProfileView(account, profile);
    }

    @Transactional
    public void changePassword(
            Long userId,
            String currentPassword,
            String newPassword,
            HttpServletRequest request
    ) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));

        if (!passwordPolicyService.matches(currentPassword, account.getPasswordHash())) {
            auditService.record(userId, "PASSWORD_CHANGE", AuditOutcome.FAILURE,
                    account.getEmail(), request, "Incorrect current password");
            throw new BusinessRuleException("Current password is incorrect.");
        }

        if (passwordPolicyService.matches(newPassword, account.getPasswordHash())) {
            throw new BusinessRuleException("New password must differ from current password.");
        }

        String newHash = passwordPolicyService.hashPassword(newPassword);
        account.changePassword(newHash, clock.instant());
        userAccountRepository.save(account);

        refreshSessionService.revokeAllForUser(userId, "PASSWORD_CHANGED");
        auditService.record(userId, "PASSWORD_CHANGE", AuditOutcome.SUCCESS,
                account.getEmail(), request, null);

        try {
            emailSender.send(new EmailMessage(
                    account.getEmail(),
                    "Your GullyGroom password was changed",
                    "<p>Your password was updated. All active sessions were signed out.</p>",
                    "Your password was updated. All active sessions were signed out."));
        } catch (RuntimeException ex) {
            log.warn("Non-fatal failure sending password change email [exceptionType={}]", ex.getClass().getSimpleName());
        }
    }

    public record AccountRow(Long id, String email, UserRole role, AccountStatus status) {}
    public record AccountPage(java.util.List<AccountRow> rows, boolean more) {}

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AccountPage lookup(String prefix, int page) {
        String term = prefix.strip();
        if (term.length() < 5 || term.length() > 254 || page < 0 || page > 1000)
            throw new BusinessRuleException("Enter at least five characters of the account email.");
        var slice = userAccountRepository.findByEmailStartingWithIgnoreCaseOrderByIdAsc(
                term, org.springframework.data.domain.PageRequest.of(page, 10));
        return new AccountPage(slice.stream().map(u -> new AccountRow(
                u.getId(), u.getEmail(), u.getRole(), u.getAccountStatus())).toList(), slice.hasNext());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void updateAccountStatus(
            Long adminUserId,
            Long targetUserId,
            AccountStatus nextStatus,
            String reason,
            HttpServletRequest request
    ) {
        if (adminUserId.equals(targetUserId)) {
            throw new BusinessRuleException("Administrators cannot modify their own account status.");
        }
        UserAccount target = userAccountRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Target user not found."));
        if (target.getRole() == UserRole.ADMIN || target.getAccountStatus() == AccountStatus.DELETED
                || target.getAccountStatus() == AccountStatus.PENDING_VERIFICATION
                || nextStatus == AccountStatus.PENDING_VERIFICATION)
            throw new BusinessRuleException("Account cannot be changed through this action.");
        target.setAccountStatus(nextStatus);
        userAccountRepository.save(target);

        if (nextStatus != AccountStatus.ACTIVE) {
            refreshSessionService.revokeAllForUser(targetUserId, "ACCOUNT_" + nextStatus.name());
        }
        auditService.record(targetUserId, "ADMIN_STATUS_CHANGE", AuditOutcome.SUCCESS,
                target.getEmail(), request, "By=" + adminUserId + ", Status=" + nextStatus + ", Reason=" + reason);
    }
}
