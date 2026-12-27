package com.gullygroom.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.mockito.Mockito.*;

class ApiAbuseLimitsTest {
    private final RedisRateLimiter limiter = mock(RedisRateLimiter.class);
    private final TrustedProxyIpResolver resolver = mock(TrustedProxyIpResolver.class);
    private final ApiAbuseLimits limits = new ApiAbuseLimits(limiter, resolver);
    private final HttpServletResponse response = mock(HttpServletResponse.class);

    private void call(String method, String path) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(method);
        when(request.getRequestURI()).thenReturn(path);
        when(resolver.resolveClientIp(request)).thenReturn("198.51.100.9");
        limits.preHandle(request, response, new Object());
    }

    @Test void publicCatalogUsesResolvedIp() {
        call("GET", "/api/v1/shops");
        verify(limiter).checkLimit("public-catalog", "198.51.100.9");
    }

    @Test void sensitiveAuthenticatedOperationUsesPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user-42", "unused", java.util.List.of()));
        try {
            call("POST", "/api/v1/visits/123/verify");
            verify(limiter).checkLimit("payment-verify", "user-42");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test void webhookIsNotCustomerRateLimited() {
        call("POST", "/api/v1/visits/webhook");
        verifyNoInteractions(limiter);
    }

    @Test void slotLookupUsesAuthenticatedAccountQuota() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user-7", "unused", java.util.List.of()));
        try {
            call("POST", "/api/v1/visits/slots");
            verify(limiter).checkLimit("slot-lookup", "user-7");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test void distinctAuthenticatedAccountsHaveDistinctKeys() {
        try {
            for (String name : java.util.List.of("user-7", "user-8")) {
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(name, "unused", java.util.List.of()));
                call("POST", "/api/v1/visits/slots");
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
        verify(limiter).checkLimit("slot-lookup", "user-7");
        verify(limiter).checkLimit("slot-lookup", "user-8");
    }

    @Test void resetCompletionUsesIpWithoutReadingToken() {
        call("POST", "/api/v1/auth/reset-password");
        verify(limiter).checkLimit("password-reset", "198.51.100.9");
    }

    @Test void financeAndMediaPostsHaveSeparateQuotas() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin-1", "unused", java.util.List.of()));
        try {
            call("POST", "/api/v1/admin/finance/settlements/123/execute");
            call("POST", "/api/v1/media/123/finish");
        } finally {
            SecurityContextHolder.clearContext();
        }
        verify(limiter).checkLimit("finance-admin", "admin-1");
        verify(limiter).checkLimit("media-upload", "admin-1");
    }
}
