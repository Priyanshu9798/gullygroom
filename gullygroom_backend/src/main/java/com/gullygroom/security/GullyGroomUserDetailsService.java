package com.gullygroom.security;

import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.IdentifierNormalizer;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Loads {@link UserAccount} credentials by normalized email or verified E.164 mobile number
 * for Spring Security {@code DaoAuthenticationProvider}.
 */
@Service
public class GullyGroomUserDetailsService implements UserDetailsService {

    private final UserAccountRepository userAccountRepository;

    public GullyGroomUserDetailsService(UserAccountRepository userAccountRepository) {
        this.userAccountRepository = userAccountRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String rawIdentifier) throws UsernameNotFoundException {
        UserAccount account = resolveAccount(rawIdentifier)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials."));

        boolean enabled = account.isEmailVerified()
                && account.getAccountStatus() == AccountStatus.ACTIVE;
        boolean accountNonLocked = account.getAccountStatus() != AccountStatus.SUSPENDED
                && account.getAccountStatus() != AccountStatus.BANNED
                && account.getAccountStatus() != AccountStatus.DELETED;

        return User.withUsername(String.valueOf(account.getId()))
                .password(account.getPasswordHash())
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + account.getRole().name())))
                .disabled(!enabled)
                .accountLocked(!accountNonLocked)
                .build();
    }

    private java.util.Optional<UserAccount> resolveAccount(String rawIdentifier) {
        if (IdentifierNormalizer.looksLikeEmail(rawIdentifier)) {
            return userAccountRepository.findByEmail(
                    IdentifierNormalizer.normalizeEmail(rawIdentifier));
        }
        try {
            String e164 = IdentifierNormalizer.normalizeRequiredMobileToE164(rawIdentifier);
            return userAccountRepository.findByMobileE164AndMobileVerifiedTrue(e164);
        } catch (RuntimeException ex) {
            return java.util.Optional.empty();
        }
    }
}
