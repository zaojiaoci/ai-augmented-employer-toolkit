package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.LlmAnalysisPayload;
import io.github.aiaugmentedemployertoolkit.dto.TaskBreakdown;
import io.github.aiaugmentedemployertoolkit.dto.TransitionPath;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisVerifierTest {

    private final AnalysisVerifier verifier = new AnalysisVerifier();

    @Test
    void acceptsCompleteAndConsistentResult() {
        assertTrue(verifier.verify(valid()).isEmpty());
    }

    @Test
    void rejectsUnparsedResult() {
        List<VerificationIssue> issues = verifier.verify(null);

        assertEquals(1, issues.size());
        assertEquals(VerificationIssue.Type.PARSE_FAILURE, issues.get(0).type());
        assertEquals("未能解析出结构化结果", issues.get(0).message());
    }

    @Test
    void rejectsMissingRatio() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(null);

        assertTrue(combined(response).contains("automationRatio 缺失"));
    }

    @Test
    void rejectsRatioOutOfRange() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(1.4);

        assertTrue(combined(response).contains("越界"));
    }

    @Test
    void rejectsEmptyTaskBreakdown() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(0.0);
        response.setTaskBreakdown(new TaskBreakdown(List.of(), List.of(), List.of()));

        assertTrue(combined(response).contains("taskBreakdown 为空"));
    }

    @Test
    void rejectsRatioContradictingTaskBreakdown() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(0.95);

        assertTrue(combined(response).contains("不一致"));
    }

    @Test
    void rejectsMissingTransitionPath() {
        AnalyzeResponse response = valid();
        response.setTransitionPath(null);

        assertTrue(combined(response).contains("transitionPath 缺失"));
    }

    @Test
    void collectsAllProblemsInsteadOfStoppingAtFirst() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(null);
        response.setSummary(" ");
        response.setTransitionPath(null);

        List<VerificationIssue> issues = verifier.verify(response);

        assertTrue(issues.size() >= 3);
        assertTrue(issues.stream().anyMatch(i -> i.message().contains("automationRatio")));
        assertTrue(issues.stream().anyMatch(i -> i.message().contains("summary")));
        assertTrue(issues.stream().anyMatch(i -> i.message().contains("transitionPath")));
    }

    private String combined(AnalyzeResponse response) {
        return verifier.verify(response).stream()
                .map(VerificationIssue::message)
                .collect(Collectors.joining("；"));
    }

    private static AnalyzeResponse valid() {
        return AnalyzeResponse.from(new LlmAnalysisPayload(
                0.5,
                "摘要",
                new TaskBreakdown(List.of("订单录入"), List.of("数据核对"), List.of("客户沟通")),
                "3 项任务中 1 项可自动化",
                "这是任务占比，不是裁员比例",
                new TransitionPath(List.of("客户沟通"), "客户关系管理专员", "学习 CRM 系统", "不是从零开始")));
    }
}
