package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.TaskBreakdown;
import io.github.aiaugmentedemployertoolkit.dto.TransitionPath;

import java.util.List;
import java.util.Locale;

/**
 * 结构化结果的确定性校验。
 * <p>
 * 只做「能被代码判定」的检查，不引入第二个模型：
 * <ul>
 *   <li>字段完整性：比例、摘要、任务拆解、比例依据、转岗路径；</li>
 *   <li>取值范围：比例必须在 0~1；</li>
 *   <li>业务自洽：比例应与「可自动化任务数 / 全部任务数」大体一致。</li>
 * </ul>
 * 校验失败时返回可回喂给模型的具体原因，供修复轮次使用。
 */
public final class AnalysisVerifier {

    /**
     * 比例与任务拆解的允许偏差。
     * 设得较宽，是为了容忍模型对「任务颗粒度」的不同切法，只拦明显自相矛盾的输出，
     * 避免把正常结果打成失败、反而拉高成本与延迟。
     */
    static final double RATIO_TOLERANCE = 0.34;

    /**
     * @return 校验失败原因；通过时返回 {@code null}
     */
    public String verify(AnalyzeResponse response) {
        if (response == null) {
            return "未能解析出结构化结果";
        }
        if (response.getAutomationRatio() == null) {
            return "automationRatio 缺失";
        }
        double ratio = response.getAutomationRatio();
        if (ratio < 0.0 || ratio > 1.0) {
            return "automationRatio 越界（应在 0~1 之间）";
        }
        if (isBlank(response.getSummary())) {
            return "summary 为空";
        }

        TaskBreakdown breakdown = response.getTaskBreakdown();
        if (breakdown == null) {
            return "taskBreakdown 缺失";
        }
        int automatable = sizeOf(breakdown.getAutomatable());
        int total = automatable + sizeOf(breakdown.getAugmentable()) + sizeOf(breakdown.getHumanOnly());
        if (total == 0) {
            return "taskBreakdown 为空";
        }
        double derived = (double) automatable / total;
        if (Math.abs(derived - ratio) > RATIO_TOLERANCE) {
            return "automationRatio 与任务拆解不一致（拆解推导约 "
                    + String.format(Locale.ROOT, "%.2f", derived)
                    + "，输出为 " + String.format(Locale.ROOT, "%.2f", ratio) + "）";
        }
        if (isBlank(response.getRatioBasis())) {
            return "ratioBasis 为空";
        }
        if (isBlank(response.getRatioDisclaimer())) {
            return "ratioDisclaimer 为空";
        }

        TransitionPath transition = response.getTransitionPath();
        if (transition == null) {
            return "transitionPath 缺失";
        }
        if (isEmpty(transition.getTransferableSkills())) {
            return "transferableSkills 为空";
        }
        if (isBlank(transition.getSuggestedRole())) {
            return "suggestedRole 为空";
        }
        if (isBlank(transition.getSkillGap())) {
            return "skillGap 为空";
        }
        return null;
    }

    private static int sizeOf(List<String> values) {
        return values == null ? 0 : values.size();
    }

    private static boolean isEmpty(List<String> values) {
        return values == null || values.isEmpty();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
