package io.github.aiaugmentedemployertoolkit.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 解析当前请求的客户端标识，用于按 IP 分桶限流。
 * <p>
 * 取不到请求上下文（例如单元测试或后台任务）时退化为 {@code global}，
 * 保证服务层不依赖 Web 层也能正常运行。
 */
public final class ClientKeyResolver {

    private ClientKeyResolver() {
    }

    public static String current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return "global";
        }
        HttpServletRequest request = servletAttributes.getRequest();
        String remote = sanitize(request.getRemoteAddr());
        // 只有请求确实来自本机/内网代理时才信任 X-Forwarded-For，
        // 避免公网客户端伪造该头绕过按 IP 分桶。
        if (isTrustedProxy(remote)) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return sanitize(forwarded.split(",")[0]);
            }
        }
        return remote;
    }

    private static boolean isTrustedProxy(String address) {
        if (address == null || address.isBlank()) {
            return false;
        }
        if ("127.0.0.1".equals(address) || "::1".equals(address)
                || "0:0:0:0:0:0:0:1".equals(address)) {
            return true;
        }
        if (address.startsWith("10.") || address.startsWith("192.168.")) {
            return true;
        }
        if (address.startsWith("172.")) {
            String[] parts = address.split("\\.");
            if (parts.length >= 2) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        // IPv6 ULA（fc00::/7）
        return address.startsWith("fc") || address.startsWith("fd");
    }

    private static String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return "global";
        }
        String trimmed = value.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
