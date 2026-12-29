package com.gullygroom.operations;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Counts handled HTTP outcomes. These are not proof of durable booking or provider settlement. */
@Configuration
class FinancialRequestMetrics implements WebMvcConfigurer {
    private final OperationalMetrics metrics;

    FinancialRequestMetrics(OperationalMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                    Object handler, Exception error) {
                if (!"POST".equals(request.getMethod())) return;
                String path = request.getRequestURI();
                String kind = "/api/v1/visits".equals(path) ? "booking_hold"
                    : path.matches("/api/v1/visits/[^/]+/verify") ? "payment_verify" : null;
                if (kind != null) metrics.request(kind, error == null ? response.getStatus() : 500);
            }
        }).addPathPatterns("/api/v1/visits", "/api/v1/visits/*/verify");
    }
}
