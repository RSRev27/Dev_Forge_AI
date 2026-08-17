package com.devforge.ai.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The filter now guards only the worker service-account path; response security headers and the
 * actuator exemption are handled centrally by {@link SecurityConfig}.
 */
class ApiKeyFilterTest {

    @Test
    void disabledFilterAllowsRequestsWithoutHeader() throws Exception {
        MockHttpServletRequest request = request("POST", "/api/worker/tasks/next");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new ApiKeyFilter(null).doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void validApiKeyAllowsRequest() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest request = request("POST", "/api/worker/tasks/next");
        request.addHeader(ApiKeyFilter.API_KEY_HEADER, " secret-key ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void invalidApiKeyRejectsRequest() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest request = request("POST", "/api/worker/tasks/next");
        request.addHeader(ApiKeyFilter.API_KEY_HEADER, "wrong-key");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("{\"error\":\"Missing or invalid API key\"}", response.getContentAsString());
    }

    @Test
    void missingApiKeyRejectsRequest() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest request = request("POST", "/api/worker/tasks/next");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void preflightRequestsBypassApiKey() throws Exception {
        ApiKeyFilter filter = new ApiKeyFilter("secret-key");
        MockHttpServletRequest optionsRequest = request("OPTIONS", "/api/worker/tasks/next");
        MockHttpServletResponse optionsResponse = new MockHttpServletResponse();
        MockFilterChain optionsChain = new MockFilterChain();

        filter.doFilter(optionsRequest, optionsResponse, optionsChain);

        assertSame(optionsRequest, optionsChain.getRequest());
    }

    private MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }
}
