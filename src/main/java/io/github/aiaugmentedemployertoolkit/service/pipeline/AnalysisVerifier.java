package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.TaskBreakdown;
import io.github.aiaugmentedemployertoolkit.dto.TransitionPath;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 结构化结果的确定性校验。
 * <p>
 * 只做「能被代码判定」的检查，不引入第二个模型；规则链会收集全部问题，
 * 而不是命中第一条就返回，便于一次修复尽可能补全。
 */
public final class AnalysisVerifier {

    /**
     * 比例与任务拆解的允许偏差。
     * 设得较宽，是为了容忍模型对「任务颗粒度」的不同切法，只拦明显自相矛盾的输出，
     * 避免把正常结果打成失败、反而拉高成本与延迟。
     */
    static final double RATIO_TOLERANCE = 0.34;

    private final List<VerificationRule> rules = List.of(
            AnalysisVerifier::checkRatioRange,
            AnalysisVerifier::checkSummary,
            AnalysisVerifier::checkTaskBreakdown,
            AnalysisVerifier::checkRatioConsistency,
            AnalysisVerifier::checkRatioBasis,
            AnalysisVerifier::checkDisclaimer,
            AnalysisVerifier::checkTransition);

    public List<VerificationIssue> verify(AnalyzeResponse response) {
        if (response == null) {
            return List.of(new VerificationIssue(
                    VerificationIssue.Type.PARSE_FAILURE, "未能解析出结构化结果"));
        }
        List<VerificationIssue> issues = new ArrayList<>();
        for (VerificationRule rule : rules) {
            rule.check(response, issues);
        }
        return List.copyOf(issues);
    }

    private static void checkRatioRange(AnalyzeResponse response, List<VerificationIssue> issues) {
        if (response.getAutomationRatio() == null) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "automationRatio 缺失");
            return;
        }
        double ratio = response.getAutomationRatio();
        if (ratio < 0.0 || ratio > 1.0) {
            add(issues, VerificationIssue.Type.INVALID_VALUE, "automationRatio 越界（应在 0~1 之间）");
        }
    }

    private static void checkSummary(AnalyzeResponse response, List<VerificationIssue> issues) {
        if (isBlank(response.getSummary())) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "summary 为空");
        }
    }

    private static void checkTaskBreakdown(AnalyzeResponse response, List<VerificationIssue> issues) {
        TaskBreakdown breakdown = response.getTaskBreakdown();
        if (breakdown == null) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "taskBreakdown 缺失");
            return;
        }
        if (totalTasks(breakdown) == 0) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "taskBreakdown 为空");
        }
    }

    private static void checkRatioConsistency(AnalyzeResponse response, List<VerificationIssue> issues) {
        Double ratioValue = response.getAutomationRatio();
        TaskBreakdown breakdown = response.getTaskBreakdown();
        if (ratioValue == null || ratioValue < 0.0 || ratioValue > 1.0) {
            return;
        }
        if (breakdown == null) {
            return;
        }
        int total = totalTasks(breakdown);
        if (total == 0) {
            return;
        }
        double derived = (double) sizeOf(breakdown.getAutomatable()) / total;
        if (Math.abs(derived - ratioValue) > RATIO_TOLERANCE) {
            add(issues, VerificationIssue.Type.RATIO_MISMATCH,
                    "automationRatio 与任务拆解不一致（拆解推导约 "
                            + String.format(Locale.ROOT, "%.2f", derived)
                            + "，输出为 " + String.format(Locale.ROOT, "%.2f", ratioValue) + "）");
        }
    }

    private static void checkRatioBasis(AnalyzeResponse response, List<VerificationIssue> issues) {
        if (isBlank(response.getRatioBasis())) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "ratioBasis 为空");
        }
    }

    private static void checkDisclaimer(AnalyzeResponse response, List<VerificationIssue> issues) {
        if (isBlank(response.getRatioDisclaimer())) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "ratioDisclaimer 为空");
        }
    }

    private static void checkTransition(AnalyzeResponse response, List<VerificationIssue> issues) {
        TransitionPath transition = response.getTransitionPath();
        if (transition == null) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "transitionPath 缺失");
            return;
        }
        if (isEmpty(transition.getTransferableSkills())) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "transferableSkills 为空");
        }
        if (isBlank(transition.getSuggestedRole())) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "suggestedRole 为空");
        }
        if (isBlank(transition.getSkillGap())) {
            add(issues, VerificationIssue.Type.MISSING_FIELD, "skillGap 为空");
        }
    }

    private static void add(List<VerificationIssue> issues, VerificationIssue.Type type, String message) {
        issues.add(new VerificationIssue(type, message));
    }

    private static int totalTasks(TaskBreakdown breakdown) {
        return sizeOf(breakdown.getAutomatable())
                + sizeOf(breakdown.getAugmentable())
                + sizeOf(breakdown.getHumanOnly());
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
