package com.gullygroom.security;

import com.gullygroom.config.AuthProperties;
import com.gullygroom.config.CorsProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Module 02 Spring Security configuration:
 * <ul>
 *   <li>Deny-by-default authorization with explicit public allowlisting.</li>
 *   <li>Stateless RS256 JWT resource server with live DB account-status enforcement.</li>
 *   <li>Cookie-based CSRF protection ({@code XSRF-TOKEN} / {@code X-XSRF-TOKEN}) for cookie-backed
 *       and public auth endpoints, while exempting Bearer-authenticated API requests.</li>
 *   <li>Strict environment-driven CORS without wildcard credentialed origins.</li>
 * </ul>
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CorsConfigurationSource corsConfigurationSource,
            ProblemDetailAuthenticationEntryPoint authenticationEntryPoint,
            ProblemDetailAccessDeniedHandler accessDeniedHandler,
            JwtDecoder jwtDecoder,
            JwtUserStatusConverter jwtUserStatusConverter,
            @Value("${springdoc.api-docs.enabled:false}") boolean apiDocsEnabled
    ) throws Exception {
        CookieCsrfTokenRepository csrfRepo = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepo.setCookiePath("/");

        RequestMatcher csrfRequiredMatcher = request -> {
            if ("POST".equals(request.getMethod()) && (request.getContextPath()+"/api/v1/visits/webhook").equals(request.getRequestURI())) return false;
            if (isSafeMethod(request.getMethod())) {
                return false;
            }
            // Cookie-backed refresh/logout endpoints MUST always require CSRF even if an Authorization header is sent
            String uri = request.getRequestURI();
            if ("/api/v1/auth/refresh".equals(uri) || "/api/v1/auth/logout".equals(uri)) {
                return true;
            }
            // Bearer-authenticated API calls are immune to CSRF
            String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (StringUtils.hasText(authHeader) && authHeader.startsWith("Bearer ")) {
                return false;
            }
            return true;
        };

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfRepo)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                        .requireCsrfProtectionMatcher(csrfRequiredMatcher))
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtUserStatusConverter))
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .headers(headers -> headers
                        .contentTypeOptions(cto -> {})
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                        .referrerPolicy(rp -> rp.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.GET,
                            "/api/v1/status",
                            "/api/v1/auth/csrf",
                            "/api/v1/shops",
                            "/api/v1/shops/**",
                            "/api/v1/amenities",
                            "/api/v1/promotions/unsubscribe",
                            "/actuator/health",
                            "/actuator/health/liveness",
                            "/actuator/health/readiness"
                    ).permitAll();

                    auth.requestMatchers(HttpMethod.POST,
                            "/api/v1/visits/webhook",
                            "/api/v1/auth/register",
                            "/api/v1/auth/verify-email",
                            "/api/v1/auth/resend-email-otp",
                            "/api/v1/auth/login",
                            "/api/v1/auth/refresh",
                            "/api/v1/auth/logout",
                            "/api/v1/auth/forgot-password",
                            "/api/v1/auth/reset-password",
                            "/api/v1/auth/account/restore",
                            "/api/v1/promotions/unsubscribe"
                    ).permitAll();

                    if (apiDocsEnabled) {
                        auth.requestMatchers(HttpMethod.GET,
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**"
                        ).permitAll();
                    }

                    auth.requestMatchers(
    org.springframework.http.HttpMethod.GET,
    "/api/v1/users/me"
).authenticated();

auth.requestMatchers(
    org.springframework.http.HttpMethod.GET,
    "/api/v1/admin/mfa/status"
).hasAnyRole("ADMIN", "ADMIN_MFA_PENDING");

auth.requestMatchers(
    org.springframework.http.HttpMethod.POST,
    "/api/v1/admin/mfa/enroll",
    "/api/v1/admin/mfa/enroll/confirm",
    "/api/v1/admin/mfa/verify",
    "/api/v1/admin/mfa/recovery"
).hasAnyRole("ADMIN", "ADMIN_MFA_PENDING");

auth.requestMatchers("/api/v1/admin/**")
    .hasRole("ADMIN");

auth.anyRequest()
    .hasAnyRole("CUSTOMER", "OWNER", "STAFF", "ADMIN");
                });

        return http.build();
    }

    private static boolean isSafeMethod(String method) {
        return HttpMethod.GET.matches(method)
                || HttpMethod.HEAD.matches(method)
                || HttpMethod.OPTIONS.matches(method)
                || HttpMethod.TRACE.matches(method);
    }

    @Bean
    public PasswordEncoder passwordEncoder(AuthProperties authProperties) {
        return new BCryptPasswordEncoder(authProperties.password().bcryptStrength());
    }

    @Bean
    public AuthenticationManager authenticationManager(
            GullyGroomUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder
    ) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsProperties.allowedOrigins());
        config.setAllowedMethods(corsProperties.allowedMethods());
        config.setAllowedHeaders(corsProperties.allowedHeaders());
        if (corsProperties.exposedHeaders() != null) {
            config.setExposedHeaders(corsProperties.exposedHeaders());
        }
        config.setAllowCredentials(corsProperties.allowCredentials());
        config.setMaxAge(corsProperties.maxAgeSeconds());

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    /**
     * Spring Security SPA CSRF handler supporting BREACH-encoded header tokens and plain cookie tokens.
     */
    static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
        private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
        private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

        @Override
        public void handle(
                HttpServletRequest request,
                jakarta.servlet.http.HttpServletResponse response,
                Supplier<CsrfToken> csrfToken
        ) {
            if (HttpMethod.GET.matches(request.getMethod())
                    && "/api/v1/auth/csrf".equals(request.getRequestURI())) {
                this.plain.handle(request, response, csrfToken);
            } else {
                this.xor.handle(request, response, csrfToken);
            }
            csrfToken.get();
        }

        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
            String headerValue = request.getHeader(csrfToken.getHeaderName());
            return (StringUtils.hasText(headerValue) ? this.plain : this.xor)
                    .resolveCsrfTokenValue(request, csrfToken);
        }
    }
}
