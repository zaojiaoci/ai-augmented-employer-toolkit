package io.github.aiaugmentedemployertoolkit.config;

import io.github.aiaugmentedemployertoolkit.config.properties.SecurityProperties;
import io.github.aiaugmentedemployertoolkit.service.security.SessionTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * 接口访问控制。
 * <p>
 * 把接口分成三类：
 * <ul>
 *   <li>公开：{@code /api/analyze*}、{@code /api/knowledge/sources} 等正常用户链路；</li>
 *   <li>运维：{@code /api/usage}、{@code /api/trace*}、{@code /api/traces}、{@code /api/evaluate}，
 *       需要 {@code X-Admin-Token}；未配置 token 时仅允许本机访问，避免公网部署忘记配置导致裸奔；</li>
 *   <li>会话数据：{@code /api/memory/{sessionId}}，需要服务端签发的 {@code X-Session-Token}。</li>
 * </ul>
 * 管理员 token 永远不下发到前端；会话凭证是 HMAC 能力凭证，只对单个 sessionId 有效。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AccessControlFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessControlFilter.class);

    private static final Set<String> ADMIN_ENDPOINTS = Set.of(
            "/api/usage",
            "/api/traces",
            "/api/evaluate"
    );
    private static final String ADMIN_TRACE_PREFIX = "/api/trace/";
    private static final String ACTUATOR_METRICS_PREFIX = "/actuator/metrics";
    private static final String MEMORY_PREFIX = "/api/memory/";
    private static final String ADMIN_HEADER = "X-Admin-Token";
    private static final String BEARER_PREFIX = "Bearer ";

    private final String adminToken;
    private final SessionTokenService sessionTokens;

    @Autowired
    public AccessControlFilter(SecurityProperties properties, SessionTokenService sessionTokens) {
        this(properties.adminToken(), sessionTokens);
    }

    public AccessControlFilter(String adminToken, SessionTokenService sessionTokens) {
        this.adminToken = adminToken == null ? "" : adminToken.trim();
        this.sessionTokens = sessionTokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path;
        try {
            // 先解码再做路径匹配，避免 /api/%75sage 这类编码绕过
            path = normalize(UriUtils.decode(pathOf(request), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            reject(response, "请求路径不合法");
            return;
        }

        if (isAdminPath(path)) {
            if (!isAdminAuthorized(request)) {
                log.warn("拒绝未授权运维接口访问：{} from {}", request.getRequestURI(), request.getRemoteAddr());
                reject(response, "需要管理员凭证");
                return;
            }
        } else if (path.startsWith(MEMORY_PREFIX)) {
            String sessionId = path.substring(MEMORY_PREFIX.length());
            if (!sessionTokens.verify(sessionId, request.getHeader(SessionTokenService.HEADER))) {
                reject(response, "会话凭证无效或已过期");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private static String normalize(String path) {
        String normalized = path;
        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private static boolean isAdminPath(String path) {
        return ADMIN_ENDPOINTS.contains(path)
                || path.startsWith(ADMIN_TRACE_PREFIX)
                || path.startsWith(ACTUATOR_METRICS_PREFIX);
    }

    private boolean isAdminAuthorized(HttpServletRequest request) {
        String presented = request.getHeader(ADMIN_HEADER);
        if (presented == null || presented.isBlank()) {
            String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization != null && authorization.startsWith(BEARER_PREFIX)) {
                presented = authorization.substring(BEARER_PREFIX.length()).trim();
            }
        }

        if (!adminToken.isEmpty()) {
            return presented != null && constantTimeEquals(adminToken, presented);
        }
        // 未配置管理员 token 时只允许本机调试，公网必须显式配置
        return isLoopback(request.getRemoteAddr());
    }

    private static boolean isLoopback(String remoteAddress) {
        return "127.0.0.1".equals(remoteAddress)
                || "::1".equals(remoteAddress)
                || "0:0:0:0:0:0:0:1".equals(remoteAddress);
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static void reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
