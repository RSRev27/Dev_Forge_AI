package com.devforge.ai.backend.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Authenticates the Python worker as a service account on {@code /api/worker/**}.
 *
 * <p>Deliberately not a {@code @Component}: any {@code Filter} bean is auto-registered by Spring
 * Boot against every request, which would run this outside the security filter chains. It is
 * instead constructed and attached to the worker chain in {@link SecurityConfig}.
 *
 * <p>Human-facing endpoints authenticate with a JWT instead, so this shared key no longer needs
 * to be handed to the browser.
 */
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String API_KEY_HEADER = "X-DevForge-Api-Key";

    private final String apiKey;

    public ApiKeyFilter(String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return apiKey.isBlank() || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!apiKeyMatches(request.getHeader(API_KEY_HEADER))) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Missing or invalid API key\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean apiKeyMatches(String providedApiKey) {
        if (providedApiKey == null) {
            return false;
        }

        byte[] expected = apiKey.getBytes(StandardCharsets.UTF_8);
        byte[] provided = providedApiKey.trim().getBytes(StandardCharsets.UTF_8);

        return MessageDigest.isEqual(expected, provided);
    }
}
