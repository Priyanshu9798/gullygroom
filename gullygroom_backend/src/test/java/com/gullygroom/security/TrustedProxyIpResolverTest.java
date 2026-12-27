package com.gullygroom.security;

import com.gullygroom.config.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TrustedProxyIpResolverTest {
    private TrustedProxyIpResolver resolver(String... proxies) {
        AuthProperties properties = mock(AuthProperties.class);
        when(properties.trustedProxy()).thenReturn(new AuthProperties.TrustedProxy(List.of(proxies)));
        return new TrustedProxyIpResolver(properties);
    }

    private HttpServletRequest request(String peer, String forwarded) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn(peer);
        when(request.getHeader("X-Forwarded-For")).thenReturn(forwarded);
        return request;
    }

    @Test void ignoresUntrustedPeerHeader() {
        assertEquals("198.51.100.8", resolver("10.0.0.0/8")
                .resolveClientIp(request("198.51.100.8", "203.0.113.9")));
    }

    @Test void findsFirstUntrustedHopFromRight() {
        assertEquals("2001:db8::9", resolver("10.0.0.0/8", "2001:db8::1")
                .resolveClientIp(request("10.0.0.4", "192.0.2.7, 2001:db8::9, 2001:db8::1")));
    }

    @Test void rejectsMalformedForwardedAddress() {
        assertEquals("10.0.0.4", resolver("10.0.0.0/8")
                .resolveClientIp(request("10.0.0.4", "victim.example")));
    }
}
