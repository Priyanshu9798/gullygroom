package com.gullygroom.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class RequestBodyLimitFilterTest {
    private final RequestBodyLimitFilter filter = new RequestBodyLimitFilter(1024, 2048);

    @Test void rejectsOversizedJsonBeforeHandler() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/visits");
        request.setContentType("application/json");
        request.setContent(new byte[1025]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request, response, chain);
        assertEquals(413, response.getStatus());
        verifyNoInteractions(chain);
    }

    @Test void passesBoundedJsonBodyUnchanged() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/visits");
        request.setContentType("application/json");
        request.setContent("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (wrapped, unused) -> assertEquals("{}",
                new String(wrapped.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        filter.doFilter(request, response, chain);
        assertEquals(200, response.getStatus());
    }

    @Test void rejectsOversizedBinaryBeforeHandler() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/media/id/finish");
        request.setContentType("application/octet-stream");
        request.setContent(new byte[2049]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request, response, chain);
        assertEquals(413, response.getStatus());
        verifyNoInteractions(chain);
    }
}
