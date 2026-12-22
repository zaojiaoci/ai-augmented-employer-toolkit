package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.LlmUsageMetrics;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;
import io.github.aiaugmentedemployertoolkit.service.trace.TokenUsage;

/**
 * LLM 调用量与 token 统计。
 * <p>
 * 放在解析之前：即使后续解析失败，本次调用成本也必须被记下来。
 */
public final class UsageMetricsStage implements AnalysisStage {

    private final LlmUsageMetrics metrics;

    public UsageMetricsStage(LlmUsageMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    public String name() {
        return "record-usage";
    }

    @Override
    public void execute(AnalysisContext context) {
        // 先写入本次尝试的 trace，再累计到全局指标：两者用途不同，不能互相替代
        context.recordUsage(TokenUsage.of(context.getLastResponse()));
        metrics.record(context.label(), context.getLastResponse());
    }
}
