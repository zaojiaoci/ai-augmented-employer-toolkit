package io.github.aiaugmentedemployertoolkit.service.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.LlmAnalysisPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.converter.BeanOutputConverter;

/**
 * LLM 返回文本的解析与序列化。
 * <p>
 * 解析策略从「尽力兜底」改为「诚实失败」：无法解析出结构化结果时返回 {@code null}，
 * 由校验阶段判定是否需要修复；不再把原始文本塞进 summary、也不再伪造 0.5 的比率。
 * 这是「假数据不能出」在解析层的落地。
 */
public final class AnalysisResponseParser {

    private static final Logger log = LoggerFactory.getLogger(AnalysisResponseParser.class);

    /** 防误读说明：这是固定安全文案，不参与分析结论，缺失时由服务补齐 */
    public static final String DEFAULT_DISCLAIMER =
            "该比率指「可自动化任务」占全部任务的比重，不等于人员缩减比例；可增强任务才是人机协作的主要机会。";

    private final ObjectMapper objectMapper;
    private final BeanOutputConverter<LlmAnalysisPayload> outputConverter =
            new BeanOutputConverter<>(LlmAnalysisPayload.class);

    public AnalysisResponseParser() {
        this(new ObjectMapper());
    }

    public AnalysisResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 解析模型返回文本。
     *
     * @return 解析成功且包含核心字段时返回结构化结果；否则返回 {@code null}
     */
    public AnalyzeResponse parse(String rawResponse) {
        String json = extractJson(rawResponse);
        if (json.isEmpty()) {
            log.warn("模型输出为空，无法解析结构化结果");
            return null;
        }
        try {
            // 先用 JSON 树做一次严格检查：避免把散文交给转换器后由默认值伪装成有效结果
            if (!objectMapper.readTree(json).isObject()) {
                log.warn("模型输出不是 JSON 对象，无法解析结构化结果");
                return null;
            }
            LlmAnalysisPayload payload = outputConverter.convert(json);
            if (payload == null) {
                log.warn("结构化结果为空");
                return null;
            }
            if (payload.getRatioDisclaimer() == null || payload.getRatioDisclaimer().isBlank()) {
                // 安全说明是固定文案，不属于分析数据，可以补齐
                payload.setRatioDisclaimer(DEFAULT_DISCLAIMER);
            }
            return AnalyzeResponse.from(payload);
        } catch (Exception e) {
            log.warn("解析 LLM 返回 JSON 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 去掉模型可能添加的 Markdown 代码围栏。
     */
    public static String extractJson(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```json")) {
            trimmed = trimmed.substring(7);
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.substring(3);
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        return trimmed.trim();
    }

    /**
     * 压缩为单行 JSON。SSE 按行传输，多行 JSON 会被拆成多个 data 事件，前端难以还原。
     */
    public String compactJson(String json) {
        if (json == null || json.isEmpty()) {
            return "";
        }
        try {
            return objectMapper.readTree(json).toString();
        } catch (Exception e) {
            log.debug("JSON 无法规范化，退化为删除换行: {}", e.getMessage());
            return json.replace("\r", "").replace("\n", " ");
        }
    }

    /**
     * 把经过护栏改写的结构化结果重新序列化为单行 JSON。
     * 序列化失败时保留护栏前的原文，至少不让前端拿到空结果。
     */
    public String toJson(AnalyzeResponse response, String fallbackJson) {
        if (response == null) {
            return fallbackJson == null ? "" : fallbackJson;
        }
        try {
            return compactJson(objectMapper.writeValueAsString(response));
        } catch (Exception e) {
            log.warn("转岗结果序列化失败，回退为原始 JSON：{}", e.getMessage());
            return fallbackJson == null ? "" : fallbackJson;
        }
    }
}
