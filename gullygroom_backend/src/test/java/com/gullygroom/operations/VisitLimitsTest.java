package com.gullygroom.operations;

import com.gullygroom.security.RedisRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import static org.mockito.Mockito.*;

class VisitLimitsTest {
    private static final class InspectableRegistry extends InterceptorRegistry {
        java.util.List<Object> entries() { return getInterceptors(); }
    }

    @Test void holdMutationUsesExistingAccountQuotaBeforeController() throws Exception {
        @SuppressWarnings("unchecked") ObjectProvider<SalonAccess> accessProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked") ObjectProvider<RedisRateLimiter> limiterProvider = mock(ObjectProvider.class);
        SalonAccess access = mock(SalonAccess.class);
        RedisRateLimiter limiter = mock(RedisRateLimiter.class);
        when(accessProvider.getObject()).thenReturn(access);
        when(limiterProvider.getObject()).thenReturn(limiter);
        when(access.actor()).thenReturn(42L);
        InspectableRegistry registry = new InspectableRegistry();
        new VisitLimits(accessProvider, limiterProvider).addInterceptors(registry);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/v1/visits");
        HandlerInterceptor booking = (HandlerInterceptor) registry.entries().get(1);
        booking.preHandle(request, mock(HttpServletResponse.class), new Object());
        verify(limiter).checkLimit("booking", "user-42");
    }
}
