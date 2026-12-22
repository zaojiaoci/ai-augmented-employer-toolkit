package io.github.aiaugmentedemployertoolkit.service.pipeline;

import java.util.ArrayList;
import java.util.List;

/**
 * 分析管线：把原先散落在 {@code AnalyzeService} 里的隐式链路拆成两段显式阶段序列。
 * <p>
 * <pre>
 * runBefore：校验 → 限流 → 载入历史 → 装配提示词
 *                        │
 *                  （模型生成边界）
 *                        │
 * runAfter ：用量统计 → 会话记忆 → 立场检测 → 结果解析 → 输出护栏
 * </pre>
 * 同步与流式共用同一份阶段定义：流式只是把生成边界换成 {@code Flux}，
 * 并在流结束后执行 {@link #runAfter(AnalysisContext)}。
 */
public final class AnalysisPipeline {

    private final List<AnalysisStage> beforeStages;
    private final List<AnalysisStage> afterStages;

    private AnalysisPipeline(List<AnalysisStage> beforeStages, List<AnalysisStage> afterStages) {
        this.beforeStages = List.copyOf(beforeStages);
        this.afterStages = List.copyOf(afterStages);
    }

    /**
     * 执行生成前的阶段。异常直接向上抛出，由服务层映射为 4xx / 5xx。
     */
    public void runBefore(AnalysisContext context) {
        execute(beforeStages, context);
    }

    /**
     * 执行生成后的阶段。
     */
    public void runAfter(AnalysisContext context) {
        execute(afterStages, context);
    }

    public List<String> beforeStageNames() {
        return namesOf(beforeStages);
    }

    public List<String> afterStageNames() {
        return namesOf(afterStages);
    }

    private static void execute(List<AnalysisStage> stages, AnalysisContext context) {
        for (AnalysisStage stage : stages) {
            stage.execute(context);
        }
    }

    private static List<String> namesOf(List<AnalysisStage> stages) {
        List<String> names = new ArrayList<>(stages.size());
        for (AnalysisStage stage : stages) {
            names.add(stage.name());
        }
        return names;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final List<AnalysisStage> beforeStages = new ArrayList<>();
        private final List<AnalysisStage> afterStages = new ArrayList<>();

        public Builder before(AnalysisStage stage) {
            beforeStages.add(stage);
            return this;
        }

        public Builder after(AnalysisStage stage) {
            afterStages.add(stage);
            return this;
        }

        public AnalysisPipeline build() {
            return new AnalysisPipeline(beforeStages, afterStages);
        }
    }
}
