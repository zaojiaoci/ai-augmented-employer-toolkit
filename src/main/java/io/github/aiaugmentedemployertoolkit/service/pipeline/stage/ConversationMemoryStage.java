package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.ConversationMemory;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 把本轮对话写入会话记忆。
 * <p>
 * 只存自然语言正文，不把结构化 JSON 塞回上下文——上一轮的 JSON 会污染后续追问。
 * 同步调用没有会话概念，直接跳过。
 */
public final class ConversationMemoryStage implements AnalysisStage {

    private final ConversationMemory memory;

    public ConversationMemoryStage(ConversationMemory memory) {
        this.memory = memory;
    }

    @Override
    public String name() {
        return "write-memory";
    }

    @Override
    public void execute(AnalysisContext context) {
        // 同步调用没有会话概念；修复轮次不重复写入，避免同一轮对话出现两条回答
        if (!context.isStreaming() || context.getRepairAttempts() > 0) {
            return;
        }
        memory.append(context.getSessionId(), context.getInput(), context.getVisibleText());
    }
}
