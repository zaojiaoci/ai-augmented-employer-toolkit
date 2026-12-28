package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.LlmAnalysisPayload;
import io.github.aiaugmentedemployertoolkit.dto.TaskBreakdown;
import io.github.aiaugmentedemployertoolkit.dto.TransitionPath;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisVerifierTest {

    private final AnalysisVerifier verifier = new AnalysisVerifier();

    @Test
    void acceptsCompleteAndConsistentResult() {
        assertNull(verifier.verify(valid()));
    }

    @Test
    void rejectsUnparsedResult() {
        assertEquals("未能解析出结构化结果", verifier.verify(null));
    }

    @Test
    void rejectsMissingRatio() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(null);

        assertEquals("automationRatio 缺失", verifier.verify(response));
    }

    @Test
    void rejectsRatioOutOfRange() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(1.4);

        assertTrue(verifier.verify(response).contains("越界"));
    }

    @Test
    void rejectsEmptyTaskBreakdown() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(0.0);
        response.setTaskBreakdown(new TaskBreakdown(List.of(), List.of(), List.of()));

        assertEquals("taskBreakdown 为空", verifier.verify(response));
    }

    @Test
    void rejectsRatioContradictingTaskBreakdown() {
        AnalyzeResponse response = valid();
        response.setAutomationRatio(0.95);

        assertTrue(verifier.verify(response).contains("不一致"));
    }

    @Test
    void rejectsMissingTransitionPath() {
        AnalyzeResponse response = valid();
        response.setTransitionPath(null);

        assertEquals("transitionPath 缺失", verifier.verify(response));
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
