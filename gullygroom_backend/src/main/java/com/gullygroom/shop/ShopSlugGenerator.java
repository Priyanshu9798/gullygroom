package com.gullygroom.shop;

import java.security.SecureRandom;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Generates URL-safe unique slugs for salon names.
 */
@Component
public class ShopSlugGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHANUM = "abcdefghijklmnopqrstuvwxyz0123456789";

    public String baseSlug(String name) {
        String normalized = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            normalized = "salon";
        }
        return normalized.length() > 100 ? normalized.substring(0, 100) : normalized;
    }

    public String withRandomSuffix(String baseSlug) {
        StringBuilder sb = new StringBuilder(baseSlug).append('-');
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHANUM.charAt(RANDOM.nextInt(ALPHANUM.length())));
        }
        return sb.toString();
    }
}
