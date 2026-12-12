package com.gullygroom.security;

import com.gullygroom.config.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Resolves the client IP address without blindly trusting {@code X-Forwarded-For} headers
 * unless the immediate TCP peer is an explicitly configured trusted proxy.
 */
@Component
public class TrustedProxyIpResolver {

    private final List<String> trustedProxies;

    public TrustedProxyIpResolver(AuthProperties authProperties) {
        List<String> configured = authProperties.trustedProxy().cidrsOrIps();
        this.trustedProxies = configured != null ? configured : List.of();
    }

    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remoteAddr = request.getRemoteAddr();
        if (trustedProxies.contains(remoteAddr)) {
            String xff = request.getHeader("X-Forwarded-For");
            if (StringUtils.hasText(xff)) {
                String first = xff.split(",")[0].trim();
                if (StringUtils.hasText(first)) {
                    return first;
                }
            }
        }
        return StringUtils.hasText(remoteAddr) ? remoteAddr : "unknown";
    }
}
