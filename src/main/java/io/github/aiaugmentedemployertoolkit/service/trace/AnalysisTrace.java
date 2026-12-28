package io.github.aiaugmentedemployertoolkit.service.trace;

import java.util.List;

/**
 * 一次分析请求的完整链路记录。
 * <p>
 * 只记录元数据，不记录用户输入与模型输出——trace 用于定位「第几次尝试、为什么失败、修没修好、花了多少 token」，
 * 而不是用来回放敏感内容。
 */
public record AnalysisTrace(
        String requestId,
        String mode,
        String sessionId,
        long startedAtEpochMs,
        long durationMs,
        TraceStatus status,
        int attemptCount,
        List<Attempt> attempts,
        String error,
        String errorCode,
        String modelName,
        String temperature,
        String promptVersion,
        List<RetrievedDocument> retrieval,
        List<ToolCall> toolCalls
) {

    /**
     * 一次生成尝试。
     *
     * @param index             第几次尝试，从 1 开始
     * @param durationMs        本次尝试耗时（含模型调用与解析校验）
     * @param usage             本次尝试的 token 消耗
     * @param verificationError 校验未通过时的具体原因；通过则为 null
     * @param error             本次尝试自身失败（模型调用/管线异常）的原因；正常则为 null
     */
    public record Attempt(
            int index,
            long durationMs,
            TokenUsage usage,
            String verificationError,
            String error
    ) {
    }
}
