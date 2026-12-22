package io.github.aiaugmentedemployertoolkit.service.trace;

/**
 * 请求级追踪的最终状态。
 * <p>
 * 与面向用户的 {@code AnalysisStatus} 分开：这里额外包含 {@link #ERROR}（模型调用或上游失败）
 * 与 {@link #CANCELLED}（客户端主动断开），这两种情况不会出现在正常的响应体里。
 */
public enum TraceStatus {
    OK,
    REPAIRED,
    INSUFFICIENT_EVIDENCE,
    ERROR,
    CANCELLED
}
