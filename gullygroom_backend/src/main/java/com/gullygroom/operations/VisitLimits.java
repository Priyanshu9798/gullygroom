package com.gullygroom.operations;

import com.gullygroom.security.RedisRateLimiter;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
class VisitLimits implements WebMvcConfigurer {

    final ObjectProvider<SalonAccess> a;
    final ObjectProvider<RedisRateLimiter> limiter;

    VisitLimits(ObjectProvider<SalonAccess> a, ObjectProvider<RedisRateLimiter> limiter) {
        this.a = a;
        this.limiter = limiter;
    }

    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler) {
                if (java.util.Set.of("POST","PUT","DELETE").contains(request.getMethod()))
                    limiter.getObject().checkLimit("booking","reputation-user-"+a.getObject().actor());
                return true;
            }
        }).addPathPatterns("/api/v1/reviews/**","/api/v1/favourites/**","/api/v1/notifications/optional/**");
        registry
            .addInterceptor(
                new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(
                        HttpServletRequest request,
                        HttpServletResponse response,
                        Object handler
                    ) {
                        String path = request.getRequestURI();
                        if ("POST".equals(request.getMethod())
                            && !path.endsWith("/slots") && !path.endsWith("/quote")
                            && !path.endsWith("/verify")) limiter
                            .getObject()
                            .checkLimit("booking", "user-" + a.getObject().actor());
                        return true;
                    }
                }
            )
            .addPathPatterns("/api/v1/visits", "/api/v1/visits/**")
            .excludePathPatterns("/api/v1/visits/webhook");
    }
}
