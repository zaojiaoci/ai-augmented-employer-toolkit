package io.github.aiaugmentedemployertoolkit.controller;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeRequest;
import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.EvaluateRequest;
import io.github.aiaugmentedemployertoolkit.dto.TransitionPath;
import io.github.aiaugmentedemployertoolkit.service.AnalysisEvaluator;
import io.github.aiaugmentedemployertoolkit.service.AnalyzeService;
import io.github.aiaugmentedemployertoolkit.service.ConversationMemory;
import io.github.aiaugmentedemployertoolkit.service.KnowledgeBaseService;
import io.github.aiaugmentedemployertoolkit.service.LlmUsageMetrics;
import io.github.aiaugmentedemployertoolkit.service.error.AnalysisErrorCode;
import io.github.aiaugmentedemployertoolkit.service.error.AnalysisException;
import io.github.aiaugmentedemployertoolkit.service.security.SessionTokenService;
import io.github.aiaugmentedemployertoolkit.service.trace.AnalysisTrace;
import io.github.aiaugmentedemployertoolkit.service.trace.AnalysisTraceStore;
import io.github.aiaugmentedemployertoolkit.service.trace.RequestIds;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @description: 岗位自动化分析接口
 * @author: zaojiaoci
 * @date: 2026年09月24日 23:24:13
 */
@RestController
@RequestMapping("/api")
public class AnalyzeController {

    private final AnalyzeService analyzeService;
    private final AnalysisEvaluator analysisEvaluator;
    private final KnowledgeBaseService knowledgeBase;
    private final LlmUsageMetrics metrics;
    private final ConversationMemory conversationMemory;
    private final AnalysisTraceStore traceStore;
    private final SessionTokenService sessionTokenService;

    public AnalyzeController(AnalyzeService analyzeService,
                             AnalysisEvaluator analysisEvaluator,
                             KnowledgeBaseService knowledgeBase,
                             LlmUsageMetrics metrics,
                             ConversationMemory conversationMemory,
                             AnalysisTraceStore traceStore,
                             SessionTokenService sessionTokenService) {
        this.analyzeService = analyzeService;
        this.analysisEvaluator = analysisEvaluator;
        this.knowledgeBase = knowledgeBase;
        this.metrics = metrics;
        this.conversationMemory = conversationMemory;
        this.traceStore = traceStore;
        this.sessionTokenService = sessionTokenService;
    }

    /**
     * 清空指定会话的对话上下文（保留长期记忆/知识库）。
     * <p>
     * 供外部评测工具调用，用于「跨会话」评测：注入事实 → 清空上下文 → 再提问，
     * 以此区分「上下文窗口还记得」与「长期记忆真的记住了」。
     */
    @DeleteMapping("/memory/{sessionId}")
    public ResponseEntity<Void> clearMemory(@PathVariable String sessionId) {
        conversationMemory.clear(sessionId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 查看指定会话的上下文历史（简化视图，仅含 role + 截断后的 text）。
     * <p>
     * 用于前端可视化展示滑动窗口记忆的当前状态，方便演示和调试。
     */
    @GetMapping("/memory/{sessionId}")
    public ConversationMemoryView memoryView(@PathVariable String sessionId) {
        var messages = conversationMemory.history(sessionId);
        List<ConversationMemoryView.Entry> entries = new ArrayList<>();
        for (var msg : messages) {
            String role = msg.getMessageType().name().toLowerCase();
            String text = msg.getText();
            entries.add(new ConversationMemoryView.Entry(role, truncate(text, 200)));
        }
        return new ConversationMemoryView(sessionId, entries.size(), entries);
    }

    private static String truncate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() > maxLen ? normalized.substring(0, maxLen) + "..." : normalized;
    }

    public record ConversationMemoryView(String sessionId, int totalMessages, List<Entry> entries) {
        public record Entry(String role, String text) {}
    }

    /**
     * 同步分析端点
     */
    @PostMapping("/analyze")
    public AnalyzeResponse analyze(@RequestBody AnalyzeRequest request) {
        return analyzeService.analyze(jobDescriptionOf(request));
    }

    /**
     * 流式分析端点（SSE），支持打字机效果和多轮追问。
     * <p>
     * 事件分两类：普通正文片段，以及最后一条以 {@code [[RESULT]]} 开头的结构化结果。
     */
    @PostMapping(value = "/analyze/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> analyzeStream(
            @RequestBody AnalyzeRequest request,
            @RequestParam(value = "sessionId", required = false) String sessionId,
            HttpServletResponse response) {
        String sid = sessionId != null && !sessionId.isBlank() ? sessionId : UUID.randomUUID().toString();
        // 会话凭证随响应头下发，前端读取历史消息时带回；管理员 token 永远不下发到前端
        response.setHeader(SessionTokenService.HEADER, sessionTokenService.issue(sid));
        return analyzeService.analyzeStream(sid, jobDescriptionOf(request));
    }

    /**
     * LLM 调用与 token 消耗统计。
     */
    @GetMapping("/usage")
    public LlmUsageMetrics.Snapshot usage() {
        return metrics.snapshot();
    }

    /**
     * 按 requestId 回查一次请求的链路记录：
     * 第几次尝试、每次的 token 消耗、校验原因、修复结果与最终状态。
     * <p>
     * requestId 与响应头 {@code X-Request-Id} 一致。
     */
    @GetMapping("/trace/{requestId}")
    public ResponseEntity<AnalysisTrace> trace(@PathVariable String requestId) {
        return traceStore.find(requestId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * 最近若干条请求链路，新的在前，便于快速排查。
     */
    @GetMapping("/traces")
    public List<AnalysisTrace> recentTraces(@RequestParam(value = "limit", defaultValue = "20") int limit) {
        return traceStore.recent(limit);
    }

    /**
     * 知识库来源及其可信度等级，供前端把"示意数据"的引用渲染成警示样式。
     */
    @GetMapping("/knowledge/sources")
    public Map<String, String> knowledgeSources() {
        return knowledgeBase.credibilityBySource();
    }

    /**
     * 回答质量评估（默认关闭）。
     * <p>
     * 用于改动提示词后做回归对比：给定同一批岗位描述，比较改前改后的相关性 / 忠实度分数。
     */
    @PostMapping("/evaluate")
    public ResponseEntity<?> evaluate(@RequestBody EvaluateRequest request) {
        if (!analysisEvaluator.isEnabled()) {
            return problem(AnalysisErrorCode.EVALUATION_DISABLED, "评估功能未开启，请设置 app.evaluation.enabled=true");
        }
        String jobDescription = request == null ? null : request.getJobDescription();
        if (jobDescription == null || jobDescription.isBlank()) {
            return problem(AnalysisErrorCode.VALIDATION, "jobDescription 不能为空");
        }

        String answer = request.getAnswer();
        AnalyzeResponse analyzed = null;
        if (answer == null || answer.isBlank()) {
            analyzed = analyzeService.analyze(jobDescription);
            answer = analyzed.getSummary();
        }
        String transition = request.getTransitionContext();
        if ((transition == null || transition.isBlank()) && analyzed != null) {
            transition = renderTransition(analyzed.getTransitionPath());
        }
        return ResponseEntity.ok(analysisEvaluator.evaluateWithTexts(jobDescription, request.getDocuments(), answer, transition));
    }

    @ExceptionHandler(AnalysisException.class)
    public ResponseEntity<ProblemDetail> handleAnalysisFailure(AnalysisException e) {
        return problem(e.code(), e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleBadRequest(IllegalArgumentException e) {
        return problem(AnalysisErrorCode.VALIDATION, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ProblemDetail> handleUpstreamFailure(IllegalStateException e) {
        return problem(AnalysisErrorCode.MODEL_ERROR, e.getMessage());
    }

    private static String jobDescriptionOf(AnalyzeRequest request) {
        return request == null ? null : request.getJobDescription();
    }

    /**
     * 把转岗路径拼成评委可读的文本（建议岗位 + 能力缺口 + 鼓励语）。
     */
    private static String renderTransition(TransitionPath path) {
        if (path == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (path.getSuggestedRole() != null) {
            sb.append("建议转岗方向：").append(path.getSuggestedRole()).append("\n");
        }
        if (path.getSkillGap() != null) {
            sb.append("能力缺口：").append(path.getSkillGap()).append("\n");
        }
        if (path.getEncouragement() != null) {
            sb.append("鼓励语：").append(path.getEncouragement());
        }
        return sb.toString();
    }

    private static ResponseEntity<ProblemDetail> problem(AnalysisErrorCode code, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(code.status(),
                detail == null || detail.isBlank() ? code.title() : detail);
        body.setTitle(code.title());
        body.setProperty("code", code.name());
        body.setProperty("requestId", RequestIds.current());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(code.status());
        if (code == AnalysisErrorCode.RATE_LIMITED) {
            builder.header(HttpHeaders.RETRY_AFTER, "1");
        }
        return builder.body(body);
    }
}
