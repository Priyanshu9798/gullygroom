package com.gullygroom.security;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Enforces password length limits (including BCrypt's 72-byte UTF-8 ceiling) and hashes passwords.
 */
@Service
public class PasswordPolicyService {

    public static final int MIN_PASSWORD_LENGTH = 12;
    public static final int MAX_BCRYPT_BYTES = 72;

    private final PasswordEncoder passwordEncoder;

    public PasswordPolicyService(AuthProperties authProperties) {
        this.passwordEncoder = new BCryptPasswordEncoder(authProperties.password().bcryptStrength());
    }

    public void validatePasswordFormat(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new BusinessRuleException(
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters long.");
        }
        int byteLength = rawPassword.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength > MAX_BCRYPT_BYTES) {
            throw new BusinessRuleException(
                    "Password exceeds maximum supported length of " + MAX_BCRYPT_BYTES + " UTF-8 bytes.");
        }
    }

    public String hashPassword(String rawPassword) {
        validatePasswordFormat(rawPassword);
        return passwordEncoder.encode(rawPassword);
    }

    public boolean matches(String rawPassword, String passwordHash) {
        if (rawPassword == null || passwordHash == null) {
            return false;
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_BYTES) {
            return false;
        }
        return passwordEncoder.matches(rawPassword, passwordHash);
    }
}
