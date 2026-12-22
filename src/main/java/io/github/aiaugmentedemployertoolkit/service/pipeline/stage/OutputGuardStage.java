package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisResponseParser;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.OutputGuard;

/**
 * 对结果施加输出层护栏。
 * <p>
 * 先脱敏正文尾部，再处理结构化结果；流式场景下护栏可能改写字段，
 * 因此需要把改写后的对象重新序列化，替换掉解析阶段的原始 JSON。
 */
public final class OutputGuardStage implements AnalysisStage {

    private final OutputGuard outputGuard;
    private final AnalysisResponseParser parser;

    public OutputGuardStage(OutputGuard outputGuard, AnalysisResponseParser parser) {
        this.outputGuard = outputGuard;
        this.parser = parser;
    }

    @Override
    public String name() {
        return "apply-output-guard";
    }

    @Override
    public void execute(AnalysisContext context) {
        context.setRestText(outputGuard.sanitize(context.getRestText()));

        AnalyzeResponse response = context.getResponse();
        if (response == null) {
            return;
        }
        outputGuard.apply(response);
        if (context.isStreaming()) {
            context.setResultJson(parser.toJson(response, context.getResultJson()));
        }
    }
}
