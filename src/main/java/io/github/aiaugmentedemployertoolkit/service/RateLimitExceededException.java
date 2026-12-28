package io.github.aiaugmentedemployertoolkit.service;

import io.github.aiaugmentedemployertoolkit.service.error.AnalysisErrorCode;
import io.github.aiaugmentedemployertoolkit.service.error.AnalysisException;

/**
 * 请求被限流拒绝。继承 {@link AnalysisException}，由 Controller 统一映射为 429 ProblemDetail。
 */
public class RateLimitExceededException extends AnalysisException {

    public RateLimitExceededException(String message) {
        super(AnalysisErrorCode.RATE_LIMITED, message);
    }
}
