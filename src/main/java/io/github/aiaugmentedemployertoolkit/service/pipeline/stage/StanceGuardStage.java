package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.OutputGuard;

/**
 * 流式正文的立场检测。
 * <p>
 * 正文已经逐字下发给前端，无法回改，因此这里只能检测并告警；
 * 结构化结果中的立场检测由 {@link OutputGuardStage} 负责（可改写）。
 */
public final class StanceGuardStage implements AnalysisStage {

    private final OutputGuard outputGuard;

    public StanceGuardStage(OutputGuard outputGuard) {
        this.outputGuard = outputGuard;
    }

    @Override
    public String name() {
        return "check-stance";
    }

    @Override
    public void execute(AnalysisContext context) {
        // 正文只在首轮下发一次；修复轮次重复检测没有意义，还会重复告警
        if (!context.isStreaming() || context.getRepairAttempts() > 0) {
            return;
        }
        outputGuard.warnIfReplacementFraming(context.getVisibleText());
    }
}
