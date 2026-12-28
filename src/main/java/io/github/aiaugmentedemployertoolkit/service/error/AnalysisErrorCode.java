package io.github.aiaugmentedemployertoolkit.service.error;

import org.springframework.http.HttpStatus;

/**
 * 分析链路的错误分类。
 * <p>
 * 每个错误码同时承载 HTTP 状态与对外标题，Controller 只负责把它映射成
 * RFC 7807 {@code ProblemDetail}，不再靠散落的 {@code Map} 拼装响应。
 */
public enum AnalysisErrorCode {

    VALIDATION(HttpStatus.BAD_REQUEST, "请求参数不合法"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),
    MODEL_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "模型响应超时"),
    MODEL_ERROR(HttpStatus.BAD_GATEWAY, "模型调用失败"),
    INSUFFICIENT_EVIDENCE(HttpStatus.UNPROCESSABLE_ENTITY, "证据不足"),
    EVALUATION_DISABLED(HttpStatus.CONFLICT, "评估功能未开启");

    private final HttpStatus status;
    private final String title;

    AnalysisErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }
}
