package io.github.aiaugmentedemployertoolkit.service.error;

/**
 * 带错误码的业务异常。
 * <p>
 * Controller 据此统一输出 {@code ProblemDetail}，trace 据此记录 {@code errorCode}，
 * 不再把所有上游问题都压成一个 {@code IllegalStateException} 字符串。
 */
public class AnalysisException extends RuntimeException {

    private final AnalysisErrorCode code;

    public AnalysisException(AnalysisErrorCode code, String detail, Throwable cause) {
        super(detail, cause);
        this.code = code;
    }

    public AnalysisException(AnalysisErrorCode code, String detail) {
        this(code, detail, null);
    }

    public AnalysisErrorCode code() {
        return code;
    }
}
