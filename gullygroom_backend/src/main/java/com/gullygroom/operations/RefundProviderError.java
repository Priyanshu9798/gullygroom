package com.gullygroom.operations;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import tools.jackson.databind.ObjectMapper;

/** Extracts bounded diagnostic fields without logging raw provider bodies or identifiers. */
final class RefundProviderError {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");
    private static final Pattern EMAIL = Pattern.compile("\\b[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\b");
    private static final Pattern URL = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern IDENTIFIER = Pattern.compile("\\b(?:pay|rfnd|order|rzp)_[A-Za-z0-9_]+\\b");
    private static final Pattern LONG_TOKEN = Pattern.compile("\\b[A-Za-z0-9_-]{16,}\\b");

    private RefundProviderError() {}

    static Detail from(byte[] body) {
        if (body == null || body.length == 0 || body.length > 8192) return new Detail("UNAVAILABLE", "Unavailable");
        try {
            var error = JSON.readTree(new String(body, StandardCharsets.UTF_8)).path("error");
            String code = error.path("code").asString("");
            if (!CODE.matcher(code).matches()) code = "UNAVAILABLE";
            String description = error.path("description").asString("");
            description = URL.matcher(description).replaceAll("[redacted]");
            description = EMAIL.matcher(description).replaceAll("[redacted]");
            description = IDENTIFIER.matcher(description).replaceAll("[redacted]");
            description = LONG_TOKEN.matcher(description).replaceAll("[redacted]");
            description = description.replaceAll("[0-9]", "#");
            description = description.replaceAll("[^\\p{L}\\p{N} .,;:()'/-]", " ").replaceAll("\\s+", " ").trim();
            if (description.isEmpty()) description = "Unavailable";
            if (description.length() > 160) description = description.substring(0, 160);
            return new Detail(code, description);
        } catch (Exception ignored) {
            return new Detail("UNAVAILABLE", "Unavailable");
        }
    }

    record Detail(String code, String description) {}
}
