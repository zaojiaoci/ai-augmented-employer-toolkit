package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.LlmUsageMetrics;
import io.github.aiaugmentedemployertoolkit.service.RateLimitExceededException;
import io.github.aiaugmentedemployertoolkit.service.RateLimiter;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 限流。
 * <p>
 * 按客户端（IP）+ 模式分桶，避免单个脚本把全站额度打满；
 * 另有一层全局日 token 预算，直接约束每天的总成本上限。
 */
public final class RateLimitStage implements AnalysisStage {

    private final RateLimiter rateLimiter;
    private final LlmUsageMetrics metrics;
    private final long dailyTokenBudget;

    public RateLimitStage(RateLimiter rateLimiter, LlmUsageMetrics metrics, long dailyTokenBudget) {
        this.rateLimiter = rateLimiter;
        this.metrics = metrics;
        this.dailyTokenBudget = Math.max(1, dailyTokenBudget);
    }

    @Override
    public String name() {
        return "rate-limit";
    }

    @Override
    public void execute(AnalysisContext context) {
        if (metrics.dailyTokens() >= dailyTokenBudget) {
            throw new RateLimitExceededException("今日分析额度已用尽，请明天再试");
        }
        String mode = context.isStreaming() ? "analyze:stream:" : "analyze:sync:";
        if (!rateLimiter.tryAcquire(mode + context.getClientKey())) {
            throw new RateLimitExceededException("分析请求过于频繁，请稍后再试");
        }
    }
}
