package com.gullygroom.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gullygroom.auth.AuthAuditService;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.security.TokenCryptoService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;

class UserAccountDeletionTest {

    private final UserAccountRepository accounts = org.mockito.Mockito.mock(UserAccountRepository.class);
    private final UserProfileRepository profiles = org.mockito.Mockito.mock(UserProfileRepository.class);
    private final PasswordPolicyService passwords = org.mockito.Mockito.mock(PasswordPolicyService.class);
    private final RefreshSessionService sessions = org.mockito.Mockito.mock(RefreshSessionService.class);
    private final AuthAuditService audit = org.mockito.Mockito.mock(AuthAuditService.class);
    private final EmailSender email = org.mockito.Mockito.mock(EmailSender.class);
    private final JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
    private final TokenCryptoService crypto = org.mockito.Mockito.mock(TokenCryptoService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2027-01-02T00:00:00Z"), ZoneOffset.UTC);
    private UserService service;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        service = new UserService(accounts, profiles, passwords, sessions, audit, email, clock, jdbc, crypto);
    }

    @Test
    void deletionRequiresCustomerAndCurrentPasswordAndRevokesSessions() {
        UserAccount customer = account(UserRole.CUSTOMER);
        when(jdbc.queryForMap(anyString(), eq(21L))).thenReturn(Map.of("account_status", "ACTIVE", "password_hash", "hash"));
        when(accounts.findById(21L)).thenReturn(Optional.of(customer));
        when(passwords.matches("current-password", "hash")).thenReturn(true);
        when(crypto.generateOpaqueToken()).thenReturn("opaque-restore-token-value-0123456789");
        when(crypto.sha256Hex("opaque-restore-token-value-0123456789")).thenReturn("a".repeat(64));

        UserService.AccountDeletionReceipt receipt = service.deleteCustomerAccount(21L,
                "current-password", "I no longer need this account", null);

        assertThat(customer.getAccountStatus()).isEqualTo(AccountStatus.DELETED);
        assertThat(receipt.restoreToken()).isEqualTo("opaque-restore-token-value-0123456789");
        assertThat(receipt.restoreUntil()).isEqualTo(Instant.parse("2027-02-01T00:00:00Z"));
        verify(sessions).revokeAllForUser(21L, "CUSTOMER_ACCOUNT_DELETION");
    }

    @Test
    void wrongPasswordDoesNotScheduleDeletion() {
        UserAccount customer = account(UserRole.CUSTOMER);
        when(jdbc.queryForMap(anyString(), eq(21L))).thenReturn(Map.of("account_status", "ACTIVE", "password_hash", "hash"));
        when(accounts.findById(21L)).thenReturn(Optional.of(customer));
        when(passwords.matches("wrong", "hash")).thenReturn(false);

        assertThatThrownBy(() -> service.deleteCustomerAccount(21L, "wrong", "I no longer need this account", null))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(customer.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
        org.mockito.Mockito.verifyNoInteractions(sessions);
    }

    @Test
    void ownerCannotUseCustomerDeletionRoute() {
        UserAccount owner = account(UserRole.OWNER);
        when(jdbc.queryForMap(anyString(), eq(21L))).thenReturn(Map.of("account_status", "ACTIVE", "password_hash", "hash"));
        when(accounts.findById(21L)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> service.deleteCustomerAccount(21L, "current-password", "I no longer need this account", null))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(owner.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
        org.mockito.Mockito.verifyNoInteractions(sessions);
    }

    @Test
    void validRestoreTokenIsSingleUseAndRequiresFreshSignIn() {
        UserAccount customer = account(UserRole.CUSTOMER);
        customer.setAccountStatus(AccountStatus.DELETED);
        UUID deletionRequest = UUID.randomUUID();
        Instant restoreUntil = clock.instant().plusSeconds(3600);
        when(crypto.sha256Hex("a".repeat(40))).thenReturn("b".repeat(64));
        when(jdbc.queryForMap(anyString(), eq("b".repeat(64)))).thenReturn(Map.of(
                "id", deletionRequest,
                "user_id", 21L,
                "restore_until", Timestamp.from(restoreUntil)));
        when(accounts.findById(21L)).thenReturn(Optional.of(customer));
        when(jdbc.update(anyString(), any(), any(), any())).thenReturn(1);

        service.restoreCustomerAccount("a".repeat(40), null);

        assertThat(customer.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
        verify(sessions).revokeAllForUser(21L, "ACCOUNT_RESTORED_SIGN_IN_REQUIRED");
    }

    private UserAccount account(UserRole role) {
        return new UserAccount("customer@example.test", null, "hash", role, AccountStatus.ACTIVE,
                true, clock.instant(), clock.instant(), clock.instant());
    }
}
