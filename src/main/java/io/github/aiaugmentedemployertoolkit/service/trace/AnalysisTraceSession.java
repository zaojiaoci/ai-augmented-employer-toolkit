package io.github.aiaugmentedemployertoolkit.service.trace;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次请求内的 trace 状态机：负责开/关尝试、累计 token、最终产出不可变快照。
 * <p>
 * 设计为单次请求私有对象，用 {@code synchronized} 保护流式场景下 tail 与 doFinally 的跨线程访问。
 */
public final class AnalysisTraceSession {

    private final String requestId;
    private final String mode;
    private final String sessionId;
    private final long startedAtEpochMs = System.currentTimeMillis();
    private final long startedAtNanos = System.nanoTime();

    private final List<AnalysisTrace.Attempt> attempts = new ArrayList<>();
    private long attemptStartedNanos;
    private TokenUsage lastUsage = TokenUsage.zero();
    private boolean attemptOpen;
    private boolean recorded;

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
                error);
    }
}
