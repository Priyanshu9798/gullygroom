package com.gullygroom.common.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gullygroom.common.api.ApiStatusController;
import com.gullygroom.common.api.SystemStatusService;
import com.gullygroom.common.web.CorrelationIdFilter;
import com.gullygroom.config.AuthProperties;
import com.gullygroom.config.ClockConfig;
import com.gullygroom.config.CorsProperties;
import com.gullygroom.security.GullyGroomUserDetailsService;
import com.gullygroom.security.JwtUserStatusConverter;
import com.gullygroom.security.ProblemDetailAccessDeniedHandler;
import com.gullygroom.security.ProblemDetailAuthenticationEntryPoint;
import com.gullygroom.security.SecurityConfig;
import com.gullygroom.security.RedisRateLimiter;
import com.gullygroom.security.TrustedProxyIpResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.gullygroom.operations.OperationalMetrics;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = {ApiStatusController.class, GlobalExceptionHandlerTest.ProbeController.class})
@Import({
        GlobalExceptionHandler.class,
        CorrelationIdFilter.class,
        ClockConfig.class,
        SecurityConfig.class,
        ProblemDetailAuthenticationEntryPoint.class,
        ProblemDetailAccessDeniedHandler.class,
        GlobalExceptionHandlerTest.TestBeans.class
})
@ActiveProfiles("test")
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SystemStatusService systemStatusService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private JwtUserStatusConverter jwtUserStatusConverter;

    @MockitoBean
    private GullyGroomUserDetailsService userDetailsService;

    @TestConfiguration
    static class TestBeans {
        @Bean
        RedisRateLimiter redisRateLimiter() {
            return org.mockito.Mockito.mock(RedisRateLimiter.class);
        }

        @Bean
        TrustedProxyIpResolver trustedProxyIpResolver() {
            return org.mockito.Mockito.mock(TrustedProxyIpResolver.class);
        }

        @Bean
        OperationalMetrics operationalMetrics(MeterRegistry registry) {
            return new OperationalMetrics(registry);
        }

        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        AuthProperties authProperties() {
            return new AuthProperties(
                    new AuthProperties.Jwt("https://api.gullygroom.in", "gullygroom-web", 900, "", ""),
                    new AuthProperties.Refresh(604800),
                    new AuthProperties.Otp("test-secret-32-bytes-minimum-length", 300, 60, 5, false),
                    new AuthProperties.PasswordReset(900),
                    new AuthProperties.Password(4),
                    new AuthProperties.Cookie("gg_refresh_token", "/api/v1/auth", false, "Lax"),
                    new AuthProperties.TrustedProxy(List.of("127.0.0.1")),
                    new AuthProperties.AdminBootstrap(false, "", "", ""));
        }

        @Bean
        CorsProperties corsProperties() {
            return new CorsProperties(
                    List.of("http://localhost:3000"),
                    List.of("GET", "POST", "OPTIONS"),
                    List.of("Content-Type", "X-Correlation-Id"),
                    List.of("X-Correlation-Id"),
                    true,
                    3600);
        }

        @Bean
        ProbeController probeController() {
            return new ProbeController();
        }
    }

    @RestController
    @RequestMapping("/api/v1/test-probes")
    static class ProbeController {

        record SamplePayload(
                @NotBlank(message = "Name is required") String name,
                @Positive(message = "Amount must be positive") int amountPaise
        ) {
        }

        @PostMapping("/validate")
        public void validate(@Valid @RequestBody SamplePayload payload) {
        }

        @GetMapping("/not-found")
        public void notFound() {
            throw new ResourceNotFoundException("Salon was not found.");
        }

        @GetMapping("/business-rule")
        public void businessRule() {
            throw new BusinessRuleException("Slot is outside salon opening hours.");
        }

        @GetMapping("/unexpected")
        public void unexpected() {
            throw new IllegalStateException("SELECT * FROM users WHERE secret='leaked_password'");
        }
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void returnsStructuredFieldErrorsForBeanValidation() throws Exception {
        mockMvc.perform(post("/api/v1/test-probes/validate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"amountPaise\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void returnsMalformedRequestForInvalidJson() throws Exception {
        mockMvc.perform(post("/api/v1/test-probes/validate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void returnsMethodNotAllowedForUnsupportedHttpMethod() throws Exception {
        mockMvc.perform(post("/api/v1/status").with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void returnsControlledDomainErrors() throws Exception {
        mockMvc.perform(get("/api/v1/test-probes/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Salon was not found."));

        mockMvc.perform(get("/api/v1/test-probes/business-rule"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void unexpectedErrorNeverLeaksInternalMessageOrSql() throws Exception {
        mockMvc.perform(get("/api/v1/test-probes/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(content().string(not(containsString("SELECT * FROM users"))))
                .andExpect(content().string(not(containsString("leaked_password"))));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void replacesUnsafeCorrelationIdHeader() throws Exception {
        mockMvc.perform(get("/api/v1/test-probes/not-found")
                        .header(CorrelationIdFilter.HEADER_NAME, "bad\r\ninjection"))
                .andExpect(status().isNotFound())
                // "bad" can legitimately occur in a generated hexadecimal UUID.
                .andExpect(header().string(CorrelationIdFilter.HEADER_NAME, org.hamcrest.Matchers.matchesPattern(
                        "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")));
    }
}
