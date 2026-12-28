package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.config.SystemPrompt;
import io.github.aiaugmentedemployertoolkit.dto.LlmAnalysisPayload;
import io.github.aiaugmentedemployertoolkit.service.ResultSplitter;
import org.springframework.ai.converter.BeanOutputConverter;

/**
 * 系统提示词装配。
 * <p>
 * 结构化输出的格式指令只在这里注入一次：需要 JSON 时追加 {@link BeanOutputConverter} 生成的 schema，
 * 追问时不追加，避免格式指令污染对话。
 */
public final class AnalysisPromptBuilder {

    private final String baseSystemPrompt;
    private final BeanOutputConverter<LlmAnalysisPayload> outputConverter =
            new BeanOutputConverter<>(LlmAnalysisPayload.class);

    public AnalysisPromptBuilder(SystemPrompt systemPrompt) {
        this.baseSystemPrompt = systemPrompt.text();
    }

    /**
     * @param structured 是否需要结构化 JSON 输出（同步调用、或流式首轮）
     * @param streaming  是否为流式调用
     */
    public String build(boolean structured, boolean streaming) {
        if (!structured) {
            return baseSystemPrompt;
        }
        StringBuilder sb = new StringBuilder(baseSystemPrompt)
                .append("\n\n## 输出格式\n")
                .append(outputConverter.getFormat());

        if (streaming) {
            sb.append("\n\n## 流式输出约定\n")
                    .append("你的回答会被流式展示给用户，请按以下顺序输出：\n")
                    .append("1. 先输出面向人的自然语言分析正文，可以使用 Markdown；\n")
                    .append("2. 正文结束后，在单独一行输出标记 ")
                    .append(ResultSplitter.PRIMARY_MARKER)
                    .append("；\n")
                    .append("3. 标记之后输出严格符合上述格式的 JSON，不要再用代码块包裹。\n");
        } else {
            sb.append("\n\n请只输出 JSON，不要输出任何其他文字。\n");
        }
        return sb.toString();
    }
}
