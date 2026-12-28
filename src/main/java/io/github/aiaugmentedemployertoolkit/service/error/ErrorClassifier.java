package io.github.aiaugmentedemployertoolkit.service.error;

import java.util.concurrent.TimeoutException;

/**
 * 把模型调用链上的异常归一为 {@link AnalysisException}。
 * <p>
 * 分类规则保持保守：只有明确的超时才归为 {@code MODEL_TIMEOUT}，
 * 其余上游异常归为 {@code MODEL_ERROR}；校验异常归为 {@code VALIDATION}。
 */
public final class ErrorClassifier {

    private ErrorClassifier() {
    }

    public static AnalysisException classify(Throwable error) {
        if (error instanceof AnalysisException analysisException) {
            return analysisException;
        }
        AnalysisException nested = findNested(error);
        if (nested != null) {
            return nested;
        }
        if (error instanceof IllegalArgumentException) {
            return new AnalysisException(AnalysisErrorCode.VALIDATION, messageOf(error), error);
        }
        if (isTimeout(error)) {
            return new AnalysisException(AnalysisErrorCode.MODEL_TIMEOUT, messageOf(error), error);
        }
        return new AnalysisException(AnalysisErrorCode.MODEL_ERROR, messageOf(error), error);
    }

    static boolean isTimeout(Throwable error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof TimeoutException) {
                return true;
            }
            String simpleName = cause.getClass().getSimpleName().toLowerCase();
            String message = cause.getMessage() == null ? "" : cause.getMessage().toLowerCase();
            if (simpleName.contains("timeout") || message.contains("timeout") || message.contains("timed out")) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    static String messageOf(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getMessage() == null) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
    }

    private static AnalysisException findNested(Throwable error) {
        Throwable cause = error.getCause();
        while (cause != null) {
            if (cause instanceof AnalysisException analysisException) {
                return analysisException;
            }
            cause = cause.getCause();
        }
        return null;
    }
}
