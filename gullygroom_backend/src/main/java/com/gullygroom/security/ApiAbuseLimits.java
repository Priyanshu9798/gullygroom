package com.gullygroom.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Targeted quotas using the existing distributed limiter and authenticated principal. */
@Component
public class ApiAbuseLimits implements HandlerInterceptor, WebMvcConfigurer {
    private final RedisRateLimiter limiter;
    private final TrustedProxyIpResolver ipResolver;

    public ApiAbuseLimits(RedisRateLimiter limiter, TrustedProxyIpResolver ipResolver) {
        this.limiter = limiter;
        this.ipResolver = ipResolver;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String contextPath = request.getContextPath();
        String path = request.getRequestURI().substring(contextPath == null ? 0 : contextPath.length());
        String method = request.getMethod();
        if ("/api/v1/visits/webhook".equals(path)) return true;

        if ("GET".equals(method) && (path.equals("/api/v1/shops") || path.startsWith("/api/v1/shops/")
                || path.equals("/api/v1/amenities"))) {
            limiter.checkLimit("public-catalog", ipResolver.resolveClientIp(request));
        } else if ("POST".equals(method) && path.equals("/api/v1/auth/reset-password")) {
            limiter.checkLimit("password-reset", ipResolver.resolveClientIp(request));
        } else if ("POST".equals(method) && (path.equals("/api/v1/visits/slots")
                || path.equals("/api/v1/visits/quote"))) {
            limiter.checkLimit("slot-lookup", principal());
        } else if ("POST".equals(method) && path.matches("/api/v1/visits/[^/]+/verify")) {
            limiter.checkLimit("payment-verify", principal());
        } else if ("POST".equals(method) && path.startsWith("/api/v1/admin/finance/")) {
            limiter.checkLimit("finance-admin", principal());
        } else if ("POST".equals(method) && path.startsWith("/api/v1/media")) {
            limiter.checkLimit("media-upload", principal());
        } else if ("POST".equals(method) && (path.startsWith("/api/v1/staff/invitations/")
                || path.matches("/api/v1/owner/shops/[^/]+/invitations(?:/.*)?"))) {
            limiter.checkDualLimit("staff-invitation", ipResolver.resolveClientIp(request), principal());
        }
        return true;
    }

    private String principal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || !authentication.isAuthenticated() ? "unknown" : authentication.getName();
    }
}
