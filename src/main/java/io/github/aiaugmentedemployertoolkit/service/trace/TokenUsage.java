package io.github.aiaugmentedemployertoolkit.service.trace;

import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * 单次模型调用的 token 消耗。
 */
public record TokenUsage(long promptTokens, long completionTokens, long totalTokens) {

    public static TokenUsage zero() {
        return new TokenUsage(0, 0, 0);
    }

    /**
     * 从模型响应中提取 usage；模型未返回 usage 时记为零，保证 trace 不缺失字段。
     */
    public static TokenUsage of(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return zero();
        }
        Usage usage = response.getMetadata().getUsage();
        if (usage == null) {
            return zero();
        }
        long prompt = usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
        long completion = usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
        return new TokenUsage(prompt, completion, prompt + completion);
    }
}
