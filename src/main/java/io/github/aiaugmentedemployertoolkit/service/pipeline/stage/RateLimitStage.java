package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.RateLimitExceededException;
import io.github.aiaugmentedemployertoolkit.service.TokenBucketRateLimiter;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 限流。
 * <p>
 * 同步与流式使用独立的桶，避免流式长连接把同步额度挤占掉。
 */
public final class RateLimitStage implements AnalysisStage {

    static final String SYNC_KEY = "analyze:sync";
    static final String STREAM_KEY = "analyze:stream";

    private final TokenBucketRateLimiter rateLimiter;

    public RateLimitStage(TokenBucketRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Override
    public String name() {
        return "rate-limit";
    }

    @Override
    public void execute(AnalysisContext context) {
        String key = context.isStreaming() ? STREAM_KEY : SYNC_KEY;
        if (!rateLimiter.tryAcquire(key)) {
            throw new RateLimitExceededException("分析请求过于频繁，请稍后再试");
        }
    }
}
