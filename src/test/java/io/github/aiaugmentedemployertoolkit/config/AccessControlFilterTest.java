package io.github.aiaugmentedemployertoolkit.config;

import io.github.aiaugmentedemployertoolkit.service.security.SessionTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AccessControlFilterTest {

    private final SessionTokenService sessionTokens = new SessionTokenService("test-secret");

    @Test
    void rejectsOpsEndpointWithoutAdminToken() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/usage");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void allowsOpsEndpointWithAdminToken() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/traces");
        request.addHeader("X-Admin-Token", "admin-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void allowsPublicAnalyzeEndpoint() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/analyze");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void rejectsMemoryWithoutSessionToken() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/memory/session-a");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void allowsMemoryWithIssuedSessionToken() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/memory/session-a");
        request.addHeader(SessionTokenService.HEADER, sessionTokens.issue("session-a"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void rejectsEncodedOrTrailingSlashBypass() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);

        MockHttpServletResponse encodedResponse = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/%75sage"),
                encodedResponse, new MockFilterChain());
        assertEquals(401, encodedResponse.getStatus());

        MockHttpServletResponse slashResponse = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/usage/"),
                slashResponse, new MockFilterChain());
        assertEquals(401, slashResponse.getStatus());
    }

    @Test
    void rejectsActuatorMetricsWithoutAdminToken() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("admin-secret", sessionTokens);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/metrics/jvm.memory.used");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void withoutConfiguredAdminTokenOnlyLoopbackIsAllowed() throws Exception {
        AccessControlFilter filter = new AccessControlFilter("", sessionTokens);

        MockHttpServletRequest local = new MockHttpServletRequest("GET", "/api/usage");
        local.setRemoteAddr("127.0.0.1");
        MockFilterChain localChain = new MockFilterChain();
        filter.doFilter(local, new MockHttpServletResponse(), localChain);
        assertNotNull(localChain.getRequest());

        MockHttpServletRequest remote = new MockHttpServletRequest("GET", "/api/usage");
        remote.setRemoteAddr("10.1.2.3");
        MockHttpServletResponse remoteResponse = new MockHttpServletResponse();
        MockFilterChain remoteChain = new MockFilterChain();
        filter.doFilter(remote, remoteResponse, remoteChain);
        assertEquals(401, remoteResponse.getStatus());
        assertNull(remoteChain.getRequest());
    }
}
