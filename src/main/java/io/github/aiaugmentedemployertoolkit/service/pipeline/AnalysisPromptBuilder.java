package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.config.SystemPrompt;
import io.github.aiaugmentedemployertoolkit.dto.LlmAnalysisPayload;
import io.github.aiaugmentedemployertoolkit.service.ResultSplitter;
import org.springframework.ai.converter.BeanOutputConverter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 系统提示词装配。
 * <p>
 * 结构化输出的格式指令只在这里注入一次：需要 JSON 时追加 {@link BeanOutputConverter} 生成的 schema，
 * 追问时不追加，避免格式指令污染对话。
 */
public final class AnalysisPromptBuilder {

    private final String baseSystemPrompt;
    private final String promptVersion;
    private final BeanOutputConverter<LlmAnalysisPayload> outputConverter =
            new BeanOutputConverter<>(LlmAnalysisPayload.class);

    public AnalysisPromptBuilder(SystemPrompt systemPrompt) {
        this.baseSystemPrompt = systemPrompt.text();
        this.promptVersion = hash(this.baseSystemPrompt);
    }

    /**
     * 系统提示词内容哈希前 8 位，写入 trace 用于区分不同提示词版本。
     */
    public String promptVersion() {
        return promptVersion;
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

    /**
     * 按校验问题类型生成修复提示：
     * 解析失败只要求 JSON；字段缺失重申 schema；比例不一致要求重算。
     */
    public String repairInstruction(List<VerificationIssue> issues) {
        Set<VerificationIssue.Type> types = issues.stream()
                .map(VerificationIssue::type)
                .collect(Collectors.toSet());

        StringBuilder sb = new StringBuilder("## 上一次输出未通过校验\n问题：\n");
        for (VerificationIssue issue : issues) {
            sb.append("- ").append(issue.message()).append('\n');
        }
        sb.append("\n修复要求：\n");
        if (types.contains(VerificationIssue.Type.PARSE_FAILURE)) {
            sb.append("- 上一次输出不是合法 JSON。只输出一个 JSON 对象本身，不要代码块、不要解释。\n");
        }
        if (types.contains(VerificationIssue.Type.MISSING_FIELD)) {
            sb.append("- 请按以下 schema 补齐缺失字段，字段名与类型必须完全一致：\n")
                    .append(outputConverter.getFormat()).append('\n');
        }
        if (types.contains(VerificationIssue.Type.INVALID_VALUE)) {
            sb.append("- 请修正取值不合法或越界的字段。\n");
        }
        if (types.contains(VerificationIssue.Type.RATIO_MISMATCH)) {
            sb.append("- 请重新计算 automationRatio，使其与任务拆解一致，并在 ratioBasis 中写明推导。\n");
        }
        sb.append("请只输出修正后的完整 JSON；不要解释，不要用代码块包裹。");
        return sb.toString();
    }

    private static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "unknown";
        }
    }
}
