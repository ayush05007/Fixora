package com.fixora.backend.config;

import com.fixora.backend.service.ActiveScanTracker;
import com.fixora.backend.service.AgentConnectionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketHandler;

import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AgentHandshakeInterceptorTest {

    private final WebSocketHandler dummyHandler = mock(WebSocketHandler.class);

    @Test
    void allowsLoopbackIpv4AndIpv6WithAbsentOrigin() {
        AgentHandshakeInterceptor interceptor = new AgentHandshakeInterceptor(
                new AgentConnectionService(new ActiveScanTracker()),
                new AgentWebSocketProperties(5000, 15000, 45000, List.of())
        );

        MockHttpServletRequest ipv4 = new MockHttpServletRequest("GET", "/ws/agent");
        ipv4.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse res4 = new MockHttpServletResponse();
        assertTrue(interceptor.beforeHandshake(
                new ServletServerHttpRequest(ipv4), new ServletServerHttpResponse(res4), dummyHandler, new HashMap<>()
        ));

        MockHttpServletRequest ipv6 = new MockHttpServletRequest("GET", "/ws/agent");
        ipv6.setRemoteAddr("::1");
        MockHttpServletResponse res6 = new MockHttpServletResponse();
        assertTrue(interceptor.beforeHandshake(
                new ServletServerHttpRequest(ipv6), new ServletServerHttpResponse(res6), dummyHandler, new HashMap<>()
        ));
    }

    @Test
    void rejectsNonLoopbackEvenWithSpoofedXForwardedForHeader() {
        AgentHandshakeInterceptor interceptor = new AgentHandshakeInterceptor(
                new AgentConnectionService(new ActiveScanTracker()),
                new AgentWebSocketProperties(5000, 15000, 45000, List.of())
        );

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/ws/agent");
        req.setRemoteAddr("192.168.1.50");
        req.addHeader("X-Forwarded-For", "127.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();

        assertFalse(interceptor.beforeHandshake(
                new ServletServerHttpRequest(req), new ServletServerHttpResponse(res), dummyHandler, new HashMap<>()
        ));
        assertEquals(HttpStatus.FORBIDDEN.value(), res.getStatus());
    }

    @Test
    void rejectsUnexpectedOriginAndAllowsExplicitlyAllowlistedOrigin() {
        AgentHandshakeInterceptor strictInterceptor = new AgentHandshakeInterceptor(
                new AgentConnectionService(new ActiveScanTracker()),
                new AgentWebSocketProperties(5000, 15000, 45000, List.of())
        );

        MockHttpServletRequest evilReq = new MockHttpServletRequest("GET", "/ws/agent");
        evilReq.setRemoteAddr("127.0.0.1");
        evilReq.addHeader(HttpHeaders.ORIGIN, "https://evil.example");
        MockHttpServletResponse evilRes = new MockHttpServletResponse();

        assertFalse(strictInterceptor.beforeHandshake(
                new ServletServerHttpRequest(evilReq), new ServletServerHttpResponse(evilRes), dummyHandler, new HashMap<>()
        ));
        assertEquals(HttpStatus.FORBIDDEN.value(), evilRes.getStatus());

        AgentHandshakeInterceptor allowlistedInterceptor = new AgentHandshakeInterceptor(
                new AgentConnectionService(new ActiveScanTracker()),
                new AgentWebSocketProperties(5000, 15000, 45000, List.of("http://localhost:5173"))
        );

        MockHttpServletRequest allowedReq = new MockHttpServletRequest("GET", "/ws/agent");
        allowedReq.setRemoteAddr("127.0.0.1");
        allowedReq.addHeader(HttpHeaders.ORIGIN, "http://localhost:5173");
        MockHttpServletResponse allowedRes = new MockHttpServletResponse();

        assertTrue(allowlistedInterceptor.beforeHandshake(
                new ServletServerHttpRequest(allowedReq), new ServletServerHttpResponse(allowedRes), dummyHandler, new HashMap<>()
        ));
    }

    @Test
    void rejectsQueryStringTokens() {
        AgentHandshakeInterceptor interceptor = new AgentHandshakeInterceptor(
                new AgentConnectionService(new ActiveScanTracker()),
                new AgentWebSocketProperties(5000, 15000, 45000, List.of())
        );

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/ws/agent");
        req.setRemoteAddr("127.0.0.1");
        req.setQueryString("token=secret123");
        MockHttpServletResponse res = new MockHttpServletResponse();

        ServerHttpRequest serverReq = new ServletServerHttpRequest(req);
        ServerHttpResponse serverRes = new ServletServerHttpResponse(res);
        assertFalse(interceptor.beforeHandshake(serverReq, serverRes, dummyHandler, new HashMap<>()));
        assertEquals(HttpStatus.FORBIDDEN.value(), res.getStatus());
    }

    @Test
    void rejectsSecondConcurrentConnectionWithConflict() {
        AgentConnectionService connectionService = new AgentConnectionService(new ActiveScanTracker());
        connectionService.markConnected("active-session");

        AgentHandshakeInterceptor interceptor = new AgentHandshakeInterceptor(
                connectionService,
                new AgentWebSocketProperties(5000, 15000, 45000, List.of())
        );

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/ws/agent");
        req.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();

        assertFalse(interceptor.beforeHandshake(
                new ServletServerHttpRequest(req), new ServletServerHttpResponse(res), dummyHandler, new HashMap<>()
        ));
        assertEquals(HttpStatus.CONFLICT.value(), res.getStatus());
    }
}
