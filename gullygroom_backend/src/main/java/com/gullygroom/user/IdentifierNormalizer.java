package com.gullygroom.user;

import com.gullygroom.common.exception.BusinessRuleException;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * Normalizes emails and international phone numbers (E.164) consistently.
 */
public final class IdentifierNormalizer {

    private static final Pattern E164_PATTERN = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    private static final Pattern INDIA_10_DIGIT = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern INDIA_12_DIGIT = Pattern.compile("^91[6-9]\\d{9}$");

    private IdentifierNormalizer() {
    }

    public static String normalizeEmail(String rawEmail) {
        if (!StringUtils.hasText(rawEmail)) {
            throw new BusinessRuleException("Email address is required.");
        }
        return rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizeOptionalMobileToE164(String rawPhone) {
        if (!StringUtils.hasText(rawPhone)) {
            return null;
        }
        return normalizeRequiredMobileToE164(rawPhone);
    }

    public static String normalizeRequiredMobileToE164(String rawPhone) {
        if (!StringUtils.hasText(rawPhone)) {
            throw new BusinessRuleException("Mobile number is required.");
        }
        String stripped = rawPhone.replaceAll("[\\s\\-().]", "");
        String candidate;
        if (INDIA_10_DIGIT.matcher(stripped).matches()) {
            candidate = "+91" + stripped;
        } else if (INDIA_12_DIGIT.matcher(stripped).matches()) {
            candidate = "+" + stripped;
        } else {
            candidate = stripped;
        }
        if (!E164_PATTERN.matcher(candidate).matches()) {
            throw new BusinessRuleException(
                    "Invalid mobile number. Enter a 10-digit Indian mobile or E.164 international number.");
        }
        return candidate;
    }

    public static boolean looksLikeEmail(String identifier) {
        return StringUtils.hasText(identifier) && identifier.contains("@");
    }

    public static String maskIdentifier(String identifier) {
        if (!StringUtils.hasText(identifier)) {
            return "unknown";
        }
        if (identifier.contains("@")) {
            int at = identifier.indexOf('@');
            if (at <= 1) {
                return "***" + identifier.substring(at);
            }
            return identifier.charAt(0) + "***" + identifier.substring(at);
        }
        if (identifier.length() > 4) {
            return "***" + identifier.substring(identifier.length() - 4);
        }
        return "***";
    }
}
