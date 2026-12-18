package com.gullygroom.operations;

import com.gullygroom.security.RedisRateLimiter;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
class VisitLimits implements WebMvcConfigurer {

    final SalonAccess a;
    final RedisRateLimiter limiter;

    VisitLimits(SalonAccess a, RedisRateLimiter limiter) {
        this.a = a;
        this.limiter = limiter;
    }

    public void addInterceptors(InterceptorRegistry registry) {
        registry
            .addInterceptor(
                new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(
                        HttpServletRequest request,
                        HttpServletResponse response,
                        Object handler
                    ) {
                        if ("POST".equals(request.getMethod())) limiter.checkLimit(
                            "booking",
                            "user-" + a.actor()
                        );
                        return true;
                    }
                }
            )
            .addPathPatterns("/api/v1/visits", "/api/v1/visits/**")
            .excludePathPatterns("/api/v1/visits/webhook");
    }
}
