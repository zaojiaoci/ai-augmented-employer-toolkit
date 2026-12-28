package io.github.aiaugmentedemployertoolkit.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 对外分析响应。
 * <p>
 * 模型生成的字段来自 {@link LlmAnalysisPayload}；{@code dataGuard} 与 {@code status}
 * 由服务端在解析、护栏与校验之后注入。这里不再承担模型 JSON schema 的职责，
 * 因此不需要用 Jackson access 注解把服务端字段排除在外。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnalyzeResponse {

    private Double automationRatio;

    private String summary;

    private TaskBreakdown taskBreakdown;

    private String ratioBasis;

    private String ratioDisclaimer;

    private TransitionPath transitionPath;

    /** 两道输出护栏的检测结果，由服务端注入 */
    private DataGuard dataGuard;

    /** 结果状态：一次通过 / 修复后通过 / 证据不足 */
    private AnalysisStatus status;

    /**
     * 把模型载荷转换为对外响应，默认状态为 {@link AnalysisStatus#OK}。
     */
    public static AnalyzeResponse from(LlmAnalysisPayload payload) {
        AnalyzeResponse response = new AnalyzeResponse();
        if (payload != null) {
            response.setAutomationRatio(payload.getAutomationRatio());
            response.setSummary(payload.getSummary());
            response.setTaskBreakdown(payload.getTaskBreakdown());
            response.setRatioBasis(payload.getRatioBasis());
            response.setRatioDisclaimer(payload.getRatioDisclaimer());
            response.setTransitionPath(payload.getTransitionPath());
        }
        response.setStatus(AnalysisStatus.OK);
        return response;
    }
}
