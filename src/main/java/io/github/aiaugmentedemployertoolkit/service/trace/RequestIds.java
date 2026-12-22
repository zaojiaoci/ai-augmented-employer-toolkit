package io.github.aiaugmentedemployertoolkit.service.trace;

import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 请求 ID 的读取与校验。
 * <p>
 * 入口过滤器会把 ID 写入 MDC；服务层在方法入口同步读取（流式也必须在此刻读取，
 * 因为 Rx 链路会在过滤器清理 MDC 之后才真正执行）。
 * 直接调用服务（如评测、测试）没有 MDC 时，生成一个一次性 ID。
 */
public final class RequestIds {

    public static final String HEADER = "X-Request-Id";

    public static final String MDC_KEY = "requestId";

    /** 只接受常见安全字符，避免把换行等注入日志 */
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private RequestIds() {
    }

    public static String current() {
        String id = MDC.get(MDC_KEY);
        return isValid(id) ? id : UUID.randomUUID().toString();
    }

    /**
     * 校验外部传入的 requestId，不合法则重新生成。
     */
    public static String sanitize(String candidate) {
        return isValid(candidate) ? candidate : UUID.randomUUID().toString();
    }

    private static boolean isValid(String value) {
        return value != null && VALID.matcher(value).matches();
    }
}
