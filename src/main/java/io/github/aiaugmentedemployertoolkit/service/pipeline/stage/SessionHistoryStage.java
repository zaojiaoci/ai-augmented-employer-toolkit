package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.ConversationMemory;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 载入会话历史，并判定是否首轮。
 * <p>
 * 只有首轮才注入结构化输出要求，追问不再重复格式指令。
 */
public final class SessionHistoryStage implements AnalysisStage {

    private final ConversationMemory memory;

    public SessionHistoryStage(ConversationMemory memory) {
        this.memory = memory;
    }

    @Override
    public String name() {
        return "load-history";
    }

    @Override
    public void execute(AnalysisContext context) {
        context.setHistory(memory.history(context.getSessionId()));
        context.setFirstTurn(context.getHistory().isEmpty());
    }
}
