package com.gullygroom.operations;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(-101)
class SlotTimingFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!"POST".equals(request.getMethod()) || !"/api/v1/visits/slots".equals(request.getRequestURI())) {
            chain.doFilter(request, response);
            return;
        }
        SlotTrace.begin();
        try { chain.doFilter(request, response); }
        finally { SlotTrace.finish(response.getStatus()); }
    }
}
