package com.devforge.ai.backend.config;

import com.devforge.ai.backend.security.JwtService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.io.IOException;

@Configuration
public class SecurityConfig {

    private final String workerApiKey;

    public SecurityConfig(
            @Value("${devforge.security.api-key:}") String workerApiKey
    ) {
        this.workerApiKey = workerApiKey;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtService jwtService) {
        return jwtService.getJwtDecoder();
    }

    /**
     * Machine-to-machine chain. The Python worker is a service account rather than a user, so it
     * keeps authenticating with the shared API key and needs no changes.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain workerSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/worker/**")
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .addFilterBefore(new ApiKeyFilter(workerApiKey), UsernamePasswordAuthenticationFilter.class);

        applySecurityHeaders(http);

        return http.build();
    }

    /**
     * Human-facing chain. Stateless JWT in the {@code Authorization} header, so there is no session
     * cookie to forge and CSRF protection is unnecessary.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers("/api/health", "/actuator/**").permitAll()

                        .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.POST, "/api/workers/**", "/api/nodes/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/workers/**", "/api/nodes/**").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.POST, "/api/tasks", "/api/tasks/**")
                        .hasAnyRole("ADMIN", "OPERATOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/conversations/**")
                        .hasAnyRole("ADMIN", "OPERATOR")
                        .requestMatchers(HttpMethod.DELETE, "/api/conversations/**")
                        .hasAnyRole("ADMIN", "OPERATOR")

                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        // Missing or unverifiable tokens are rejected here, before the request
                        // reaches the authorization rules.
                        .authenticationEntryPoint((request, response, exception) ->
                                writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED,
                                        "Authentication required")))
                // A valid token whose role is insufficient falls through to here instead.
                .exceptionHandling(exceptions -> exceptions
                        .accessDeniedHandler((request, response, exception) ->
                                writeJsonError(response, HttpServletResponse.SC_FORBIDDEN,
                                        "Your role does not permit this action")));

        applySecurityHeaders(http);

        return http.build();
    }

    private void applySecurityHeaders(HttpSecurity http) throws Exception {
        http.headers(headers -> headers
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                .cacheControl(Customizer.withDefaults())
                .contentTypeOptions(Customizer.withDefaults()));
    }

    /** Maps the single-valued {@code role} claim onto a Spring Security {@code ROLE_*} authority. */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();
        authoritiesConverter.setAuthorityPrefix("ROLE_");
        authoritiesConverter.setAuthoritiesClaimName(JwtService.ROLE_CLAIM);

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);

        return converter;
    }

    private void writeJsonError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
