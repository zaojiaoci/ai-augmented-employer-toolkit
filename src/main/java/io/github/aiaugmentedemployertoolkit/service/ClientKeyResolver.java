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
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return sanitize(forwarded.split(",")[0]);
        }
        return sanitize(request.getRemoteAddr());
    }

    private static String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return "global";
        }
        String trimmed = value.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
