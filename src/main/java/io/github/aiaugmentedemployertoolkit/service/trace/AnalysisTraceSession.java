package io.github.aiaugmentedemployertoolkit.service.trace;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次请求内的 trace 状态机：负责开/关尝试、累计 token、最终产出不可变快照。
 * <p>
 * 设计为单次请求私有对象，用 {@code synchronized} 保护流式场景下 tail 与 doFinally 的跨线程访问。
 */
public final class AnalysisTraceSession {

    /** 通过 ToolContext 传给工具，用于把工具调用写回当前请求的 trace。 */
    public static final String CONTEXT_KEY = "analysisTraceSession";

    private final String requestId;
    private final String mode;
    private final String sessionId;
    private final long startedAtEpochMs = System.currentTimeMillis();
    private final long startedAtNanos = System.nanoTime();

    private final List<AnalysisTrace.Attempt> attempts = new ArrayList<>();
    private final List<RetrievedDocument> retrieval = new ArrayList<>();
    private final List<ToolCall> toolCalls = new ArrayList<>();
    private long attemptStartedNanos;
    private TokenUsage lastUsage = TokenUsage.zero();
    private boolean attemptOpen;
    private boolean recorded;
    private String errorCode;
    private String modelName;
    private String temperature = "provider-default";
    private String promptVersion;

    public AnalysisTraceSession(String requestId, String mode, String sessionId) {
        this.requestId = requestId;
        this.mode = mode;
        this.sessionId = sessionId;
    }

    public String requestId() {
        return requestId;
    }

    public synchronized void beginAttempt() {
        this.attemptOpen = true;
        this.attemptStartedNanos = System.nanoTime();
        this.lastUsage = TokenUsage.zero();
    }

    public synchronized void recordUsage(TokenUsage usage) {
        if (attemptOpen && usage != null) {
            this.lastUsage = usage;
        }
    }

    /**
     * 记录本次请求的错误分类；成功请求保持 null。
     */
    public synchronized void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public synchronized void setModelInfo(String modelName, String temperature) {
        this.modelName = modelName;
        if (temperature != null && !temperature.isBlank()) {
            this.temperature = temperature;
        }
    }

    public synchronized void setPromptVersion(String promptVersion) {
        this.promptVersion = promptVersion;
    }

    /**
     * 召回结果每次生成尝试可能不同，以最后一次为准。
     */
    public synchronized void recordRetrieval(List<RetrievedDocument> documents) {
        this.retrieval.clear();
        if (documents != null) {
            this.retrieval.addAll(documents);
        }
    }

    public synchronized void recordToolCall(ToolCall call) {
        if (call != null) {
            this.toolCalls.add(call);
        }
    }

    public synchronized void endAttempt(String verificationError, String error) {
        if (!attemptOpen) {
            return;
        }
        long durationMs = Math.max(0, (System.nanoTime() - attemptStartedNanos) / 1_000_000);
        attempts.add(new AnalysisTrace.Attempt(
                attempts.size() + 1, durationMs, lastUsage, verificationError, error));
        this.attemptOpen = false;
        this.lastUsage = TokenUsage.zero();
    }

    /**
     * 结束本次请求并生成快照。重复调用只返回一次非 null，避免 trace 被记录两遍。
     */
    public synchronized AnalysisTrace finish(TraceStatus status, String error) {
        if (recorded) {
            return null;
        }
        recorded = true;
        // 异常中断时可能还有未关闭的尝试，补一条，保证 attemptCount 与实际调用次数一致
        endAttempt(null, error);

        long durationMs = Math.max(0, (System.nanoTime() - startedAtNanos) / 1_000_000);
        return new AnalysisTrace(
                requestId,
                mode,
                sessionId,
                startedAtEpochMs,
                durationMs,
                status,
                attempts.size(),
                List.copyOf(attempts),
                error,
                errorCode,
                modelName,
                temperature,
                promptVersion,
                List.copyOf(retrieval),
                List.copyOf(toolCalls));
    }
}
