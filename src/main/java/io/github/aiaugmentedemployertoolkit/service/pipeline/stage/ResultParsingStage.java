package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.dto.AnalysisStatus;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisResponseParser;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 把模型输出解析为结构化结果。
 * <p>
 * 同步调用解析整个输出；流式调用只解析标记之后的 JSON，
 * 模型没给标记时保持「只有正文」的降级形态，不硬造结构化结果。
 */
public final class ResultParsingStage implements AnalysisStage {

    private final AnalysisResponseParser parser;

    public ResultParsingStage(AnalysisResponseParser parser) {
        this.parser = parser;
    }

    @Override
    public String name() {
        return "parse-result";
    }

    @Override
    public void execute(AnalysisContext context) {
        if (!context.isStreaming()) {
            context.setResponse(parser.parse(context.getRawOutput()));
            markRepaired(context);
            return;
        }

        String rawResult = context.getRawResult();
        if (rawResult.isBlank()) {
            return;
        }
        String json = parser.compactJson(AnalysisResponseParser.extractJson(rawResult));
        context.setResultJson(json);
        if (!json.isEmpty()) {
            context.setResponse(parser.parse(rawResult));
            markRepaired(context);
        }
    }

    /**
     * 修复轮次产出的结果标记为 REPAIRED，让前端与 trace 能区分「一次就过」和「修过才过」。
     * 必须在输出护栏重新序列化之前完成。
     */
    private static void markRepaired(AnalysisContext context) {
        if (context.getRepairAttempts() > 0 && context.getResponse() != null) {
            context.getResponse().setStatus(AnalysisStatus.REPAIRED);
        }
    }
}
