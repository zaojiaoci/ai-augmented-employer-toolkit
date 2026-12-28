package io.github.aiaugmentedemployertoolkit.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

/**
 * LLM 调用量与 token 消耗统计。
 * <p>
 * 同时支持两种暴露方式：
 * <ol>
 *   <li>进程内累计 + {@link #snapshot()} → {@code GET /api/usage} 自造端点（保持向后兼容）</li>
 *   <li>Micrometer {@link MeterBinder} → {@code /actuator/metrics} + Prometheus 自动采集</li>
 * </ol>
 * 注册为 MeterBinder 后，Spring Boot 会自动把这些指标注册到 {@link MeterRegistry}，
 * 无需手写配置。
 */
@Component
public class LlmUsageMetrics implements MeterBinder {

    private static final Logger log = LoggerFactory.getLogger(LlmUsageMetrics.class);

    private final AtomicLong callCount = new AtomicLong();
    private final AtomicLong errorCount = new AtomicLong();
    private final AtomicLong promptTokens = new AtomicLong();
    private final AtomicLong completionTokens = new AtomicLong();
    private final AtomicLong dailyTokens = new AtomicLong();
    private volatile LocalDate tokenDay = LocalDate.now();

    @Override
    public void bindTo(MeterRegistry registry) {
        // 每个指标都带 label=llm（便于 Actuator/metrics 里过滤）
        registry.gauge("llm.calls", callCount);
        registry.gauge("llm.errors", errorCount);
        registry.gauge("llm.prompt.tokens", promptTokens);
        registry.gauge("llm.completion.tokens", completionTokens);
        // 三参数版本：传入原子长整型对象 + 取值函数，避免 lambda 的重载歧义
        registry.gauge("llm.total.tokens", this,
                (LlmUsageMetrics m) -> m.promptTokens.get() + m.completionTokens.get());
    }

    /**
     * 记录一次调用。流式场景下应在流结束后只记录一次（使用最后一个带 usage 的响应）。
     */
    public void record(String label, ChatResponse response) {
        callCount.incrementAndGet();
        Usage usage = usageOf(response);
        if (usage == null) {
            log.info("LLM 调用 [{}] 完成（模型未返回 usage）", label);
            return;
        }
        long prompt = nullSafe(usage.getPromptTokens());
        long completion = nullSafe(usage.getCompletionTokens());
        promptTokens.addAndGet(prompt);
        completionTokens.addAndGet(completion);
        rolloverIfNeeded();
        dailyTokens.addAndGet(prompt + completion);
        log.info("LLM 调用 [{}] 完成，prompt={} completion={} total={}",
                label, prompt, completion, prompt + completion);
    }

    /**
     * 当日累计 token 消耗，用于日预算限流。
     */
    public long dailyTokens() {
        rolloverIfNeeded();
        return dailyTokens.get();
    }

    private synchronized void rolloverIfNeeded() {
        LocalDate today = LocalDate.now();
        if (!today.equals(tokenDay)) {
            tokenDay = today;
            dailyTokens.set(0);
        }
    }

    public void recordError(String label) {
        errorCount.incrementAndGet();
        log.warn("LLM 调用 [{}] 失败", label);
    }

    public Snapshot snapshot() {
        return new Snapshot(callCount.get(),
                promptTokens.get(),
                completionTokens.get(),
                promptTokens.get() + completionTokens.get(),
                errorCount.get());
    }

    private static Usage usageOf(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return null;
        }
        return response.getMetadata().getUsage();
    }

    private static long nullSafe(Integer value) {
        return value == null ? 0L : value.longValue();
    }

    public record Snapshot(long callCount, long promptTokens, long completionTokens, long totalTokens,
                           long errorCount) {
    }
}
