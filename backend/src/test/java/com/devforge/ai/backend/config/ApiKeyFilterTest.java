package com.devforge.ai.backend.config;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class ApiKeyFilterTest {

    @Test
    void disabledFilterAllowsRequestsWithoutHeader() throws Exception {
        MockHttpServletRequest request = request("GET", "/api/tasks");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new ApiKeyFilter(null).doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void validApiKeyAllowsRequestAndAddsSecurityHeaders() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest request = request("GET", "/api/tasks");
        request.addHeader(ApiKeyFilter.API_KEY_HEADER, " secret-key ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("DENY", response.getHeader("X-Frame-Options"));
        assertEquals("no-referrer", response.getHeader("Referrer-Policy"));
        assertEquals("no-store", response.getHeader("Cache-Control"));
    }

    @Test
    void invalidApiKeyRejectsRequest() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest request = request("POST", "/api/tasks");
        request.addHeader(ApiKeyFilter.API_KEY_HEADER, "wrong-key");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("{\"error\":\"Missing or invalid API key\"}", response.getContentAsString());
    }

    @Test
    void missingApiKeyRejectsRequest() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest request = request("GET", "/api/tasks");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void actuatorAndOptionsRequestsBypassApiKey() throws ServletException, IOException {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest actuatorRequest = request("GET", "/actuator/health");
        MockHttpServletResponse actuatorResponse = new MockHttpServletResponse();
        MockFilterChain actuatorChain = new MockFilterChain();
        MockHttpServletRequest optionsRequest = request("OPTIONS", "/api/tasks");
        MockHttpServletResponse optionsResponse = new MockHttpServletResponse();
        MockFilterChain optionsChain = new MockFilterChain();

        filter.doFilter(actuatorRequest, actuatorResponse, actuatorChain);
        filter.doFilter(optionsRequest, optionsResponse, optionsChain);

        assertSame(actuatorRequest, actuatorChain.getRequest());
        assertSame(optionsRequest, optionsChain.getRequest());
    }

    private MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }
}
