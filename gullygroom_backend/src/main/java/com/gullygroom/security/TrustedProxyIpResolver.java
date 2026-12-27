package com.gullygroom.security;

import com.gullygroom.config.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.net.Inet6Address;
import java.net.InetAddress;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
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
        if (isTrusted(remoteAddr)) {
            String xff = request.getHeader("X-Forwarded-For");
            if (StringUtils.hasText(xff)) {
                String[] hops = xff.split(",", -1);
                for (int index = hops.length - 1; index >= 0; index--) {
                    String hop = hops[index].trim();
                    if (!isIpLiteral(hop)) {
                        return StringUtils.hasText(remoteAddr) ? remoteAddr : "unknown";
                    }
                    if (!isTrusted(hop)) {
                        return hop;
                    }
                }
            }
        }
        return StringUtils.hasText(remoteAddr) ? remoteAddr : "unknown";
    }

    private boolean isTrusted(String address) {
        if (!isIpLiteral(address)) return false;
        return trustedProxies.stream().anyMatch(proxy -> new IpAddressMatcher(proxy).matches(address));
    }

    private boolean isIpLiteral(String address) {
        if (address == null || address.isBlank()) return false;
        if (address.contains(":")) {
            if (!address.matches("[0-9a-fA-F:.]+")) return false;
            try {
                return InetAddress.getByName(address) instanceof Inet6Address;
            } catch (java.net.UnknownHostException ex) {
                return false;
            }
        }
        if (!address.matches("[0-9.]+")) return false;
        String[] octets = address.split("\\.", -1);
        if (octets.length != 4) return false;
        for (String octet : octets) {
            if (octet.isEmpty() || octet.length() > 3 || Integer.parseInt(octet) > 255) return false;
        }
        return true;
    }
}
