package io.github.aiaugmentedemployertoolkit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aiaugmentedemployertoolkit.config.SystemPrompt;
import io.github.aiaugmentedemployertoolkit.config.properties.AnalysisProperties;
import io.github.aiaugmentedemployertoolkit.config.properties.RateLimitProperties;
import io.github.aiaugmentedemployertoolkit.dto.AnalysisStatus;
import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.service.error.AnalysisErrorCode;
import io.github.aiaugmentedemployertoolkit.service.error.AnalysisException;
import io.github.aiaugmentedemployertoolkit.service.error.ErrorClassifier;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisPipeline;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisPromptBuilder;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisResponseParser;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisVerifier;
import io.github.aiaugmentedemployertoolkit.service.pipeline.OutputGuard;
import io.github.aiaugmentedemployertoolkit.service.pipeline.RepairPolicy;
import io.github.aiaugmentedemployertoolkit.service.pipeline.VerificationIssue;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.ConversationMemoryStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.InputValidationStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.OutputGuardStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.PromptAssemblyStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.RateLimitStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.ResultParsingStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.SessionHistoryStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.StanceGuardStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.UsageMetricsStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.stage.VerifyStage;
import io.github.aiaugmentedemployertoolkit.service.trace.AnalysisTraceSession;
import io.github.aiaugmentedemployertoolkit.service.trace.AnalysisTraceStore;
import io.github.aiaugmentedemployertoolkit.service.trace.RequestIds;
import io.github.aiaugmentedemployertoolkit.service.trace.RetrievalTraceRecorder;
import io.github.aiaugmentedemployertoolkit.service.trace.TraceStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 岗位自动化分析核心业务。
 * <p>
 * 本类只负责三件事：编排管线、处理模型生成边界（同步 call / 流式 stream）、
 * 在校验失败时执行一次修复环路。校验、限流、历史、提示词、用量、记忆、立场、解析、护栏、校验
 * 都在 {@link AnalysisPipeline} 的 Stage 中完成，同步与流式共用同一份阶段定义。
 * <p>
 * 环路形态：
 * <pre>
 * 生成 → 解析 → 校验 ──通过──▶ 输出
 *            ▲          │
 *            └── 修复 ◀──┘（最多 max-repairs 次）
 * 仍不通过 → 返回 INSUFFICIENT_EVIDENCE，不伪造比例
 * </pre>
 */
@Service
public class AnalyzeService {

    private static final Logger log = LoggerFactory.getLogger(AnalyzeService.class);

    /** 流式结果事件前缀，前端据此识别结构化结果 */
    public static final String RESULT_EVENT_PREFIX = "[[RESULT]]";

    private final ChatClient chatClient;
    private final AnalysisPipeline pipeline;
    private final AnalysisPromptBuilder promptBuilder;
    private final AnalysisResponseParser parser;
    private final OutputGuard outputGuard;
    private final LlmUsageMetrics metrics;
    private final RepairPolicy repairPolicy;

    private final long timeoutSeconds;
    private final long streamTimeoutSeconds;
    private final int maxRetries;
    private final AnalysisTraceStore traceStore;

    /**
     * 测试用构造器：修复次数默认 1 次，trace 存到独立的本地 store。
     */
    public AnalyzeService(ChatClient chatClient,
                          SystemPrompt systemPrompt,
                          ConversationMemory memory,
                          InputValidator validator,
                          TokenBucketRateLimiter rateLimiter,
                          LlmUsageMetrics metrics,
                          KnowledgeBaseService knowledgeBase,
                          long timeoutSeconds,
                          long streamTimeoutSeconds,
                          int maxRetries) {
        this(chatClient, systemPrompt, memory, validator, rateLimiter, metrics, knowledgeBase,
                new AnalysisProperties(timeoutSeconds, streamTimeoutSeconds, maxRetries, 1, 2000),
                new RateLimitProperties(20, 10, 10000, 2_000_000),
                new AnalysisTraceStore(200), new ObjectMapper());
    }

    @Autowired
    public AnalyzeService(ChatClient chatClient,
                          SystemPrompt systemPrompt,
                          ConversationMemory memory,
                          InputValidator validator,
                          TokenBucketRateLimiter rateLimiter,
                          LlmUsageMetrics metrics,
                          KnowledgeBaseService knowledgeBase,
                          AnalysisProperties analysis,
                          RateLimitProperties rateLimit,
                          AnalysisTraceStore traceStore,
                          ObjectMapper objectMapper) {
        this.chatClient = chatClient;
        this.metrics = metrics;
        this.traceStore = traceStore;
        this.promptBuilder = new AnalysisPromptBuilder(systemPrompt);
        this.repairPolicy = new RepairPolicy(analysis.maxRepairs(), promptBuilder);
        this.parser = new AnalysisResponseParser(objectMapper);
        this.outputGuard = new OutputGuard(knowledgeBase, new StanceGuard());
        this.pipeline = AnalysisPipeline.builder()
                .before(new InputValidationStage(validator))
                .before(new RateLimitStage(rateLimiter, metrics, rateLimit.dailyTokenBudget()))
                .before(new SessionHistoryStage(memory))
                .before(new PromptAssemblyStage(promptBuilder, validator))
                .after(new UsageMetricsStage(metrics))
                .after(new ConversationMemoryStage(memory))
                .after(new StanceGuardStage(outputGuard))
                .after(new ResultParsingStage(parser))
                .after(new VerifyStage(new AnalysisVerifier()))
                .after(new OutputGuardStage(outputGuard, parser))
                .build();
        this.timeoutSeconds = analysis.timeoutSeconds();
        this.streamTimeoutSeconds = analysis.streamTimeoutSeconds();
        this.maxRetries = analysis.maxRetries();

        log.info("分析管线已装配：before={} after={} maxRepairs={}",
                pipeline.beforeStageNames(), pipeline.afterStageNames(), analysis.maxRepairs());
    }

    /**
     * 同步分析：管线前置 → 生成 → 管线后置 →（校验失败时）修复重跑。
     */
    public AnalyzeResponse analyze(String jobDescription) {
        AnalysisContext context = new AnalysisContext(
                AnalysisContext.Mode.SYNC, null, jobDescription, RequestIds.current());
        context.setClientKey(ClientKeyResolver.current());
        try {
            pipeline.runBefore(context);
        } catch (RuntimeException e) {
            AnalysisException classified = ErrorClassifier.classify(e);
            context.setTraceErrorCode(classified.code().name());
            traceStore.record(context.finishTrace(TraceStatus.ERROR, rootMessage(e)));
            throw e;
        }

        try {
            AnalyzeResponse response = executeSyncWithRepair(context);
            traceStore.record(context.finishTrace(context.resolveTraceStatus(), context.getTraceError()));
            return response;
        } catch (RuntimeException e) {
            AnalysisException classified = ErrorClassifier.classify(e);
            metrics.recordError(context.label());
            context.setTraceErrorCode(classified.code().name());
            context.setTraceError(rootMessage(e));
            traceStore.record(context.finishTrace(TraceStatus.ERROR, context.getTraceError()));
            throw classified;
        }
    }

    /**
     * 流式分析（SSE），支持多轮追问。
     * <p>
     * 首次分析（无历史）时系统会追加结构化输出要求；追问时不追加，返回自由文本。
     * 输出由两类事件组成：普通正文片段，以及最后一条以 {@link #RESULT_EVENT_PREFIX} 开头的结构化结果。
     * <p>
     * 流式正文已经下发，无法回改；因此修复只重跑结构化结果，不重发正文。
     */
    public Flux<String> analyzeStream(String sessionId, String userText) {
        AnalysisContext context = new AnalysisContext(
                AnalysisContext.Mode.STREAM, sessionId, userText, RequestIds.current());
        context.setClientKey(ClientKeyResolver.current());
        try {
            pipeline.runBefore(context);
        } catch (RuntimeException e) {
            AnalysisException classified = ErrorClassifier.classify(e);
            context.setTraceErrorCode(classified.code().name());
            traceStore.record(context.finishTrace(TraceStatus.ERROR, rootMessage(e)));
            // 校验/限流发生在响应提交前，同步抛出才能由 Controller 映射为 ProblemDetail
            if (e instanceof IllegalArgumentException || e instanceof AnalysisException) {
                throw e;
            }
            return Flux.error(e);
        }

        // 流式请求的第一次尝试从这里开始计时；subscribe 之后才真正调用模型
        context.beginAttempt();

        ResultSplitter splitter = new ResultSplitter();
        AtomicReference<ChatResponse> lastResponseWithUsage = new AtomicReference<>();

        Flux<String> body = chatClient.prompt()
                .system(context.getSystemPrompt())
                .messages(context.getHistory())
                .user(context.getUserMessage())
                .toolContext(Map.of(AnalysisTraceSession.CONTEXT_KEY, context.getTraceSession()))
                .stream()
                .chatResponse()
                .timeout(Duration.ofSeconds(streamTimeoutSeconds))
                .doOnNext(response -> {
                    if (hasUsage(response)) {
                        lastResponseWithUsage.set(response);
                    }
                    RetrievalTraceRecorder.record(context, response);
                })
                .map(AnalyzeService::textOf)
                .filter(text -> !text.isEmpty())
                .map(splitter::accept)
                .map(outputGuard::sanitize)
                .filter(piece -> !piece.isEmpty());

        Flux<String> tail = Flux.defer(() -> {
            context.setLastResponse(lastResponseWithUsage.get());
            context.setVisibleText(splitter.getVisibleText());
            context.setRestText(splitter.drainVisible());
            context.setRawResult(splitter.drainResult());
            pipeline.runAfter(context);
            context.endAttempt(context.getVerificationError(), null);
            return repairStream(context).thenMany(Flux.defer(() -> emit(context)));
        });

        return body.concatWith(tail)
                .doOnSubscribe(subscription -> MDC.put(RequestIds.MDC_KEY, context.getRequestId()))
                .onErrorResume(error -> {
                    AnalysisException classified = ErrorClassifier.classify(error);
                    metrics.recordError(context.label());
                    context.setTraceErrorCode(classified.code().name());
                    context.setTraceError(rootMessage(error));
                    return Flux.error(classified);
                })
                .doFinally(signal -> {
                    TraceStatus status;
                    String error;
                    if (signal == SignalType.ON_ERROR) {
                        status = TraceStatus.ERROR;
                        error = context.getTraceError();
                    } else if (signal == SignalType.CANCEL) {
                        status = TraceStatus.CANCELLED;
                        error = "client cancelled";
                    } else {
                        status = context.resolveTraceStatus();
                        error = context.getTraceError();
                    }
                    traceStore.record(context.finishTrace(status, error));
                    MDC.remove(RequestIds.MDC_KEY);
                });
    }

    /**
     * 同步修复环路：首次生成 → 解析 → 校验；失败则带校验原因重跑，最多 maxRepairs 次。
     */
    private AnalyzeResponse executeSyncWithRepair(AnalysisContext context) {
        runAttempt(context, true);

        while (repairPolicy.shouldRepair(context)) {
            log.warn("分析结果未通过校验，触发第 {} 次修复：{}",
                    context.getRepairAttempts() + 1, context.getVerificationError());
            repairPolicy.prepareNext(context);
            try {
                runAttempt(context, false);
            } catch (RuntimeException e) {
                metrics.recordError(context.label());
                String message = rootMessage(e);
                log.warn("修复调用失败，降级为证据不足：{}", message);
                context.setTraceErrorCode(ErrorClassifier.classify(e).code().name());
                context.setTraceError(message);
                context.setVerificationIssues(List.of(new VerificationIssue(
                        VerificationIssue.Type.REPAIR_FAILED, "修复调用失败：" + message)));
                break;
            }
        }

        if (context.hasVerificationIssues()) {
            log.warn("修复后仍未通过校验，返回证据不足：{}", context.getVerificationError());
            context.setTraceErrorCode(AnalysisErrorCode.INSUFFICIENT_EVIDENCE.name());
            AnalyzeResponse fallback = insufficientEvidence(context.getVerificationError());
            context.setResponse(fallback);
            return fallback;
        }
        return context.getResponse();
    }

    /**
     * 执行一次「生成 → 后置管线」，并保证无论成功失败都关闭 trace 尝试。
     */
    private void runAttempt(AnalysisContext context, boolean withRetry) {
        context.beginAttempt();
        try {
            invokeModel(context, withRetry);
            RetrievalTraceRecorder.record(context, context.getLastResponse());
            pipeline.runAfter(context);
            context.endAttempt(context.getVerificationError(), null);
        } catch (RuntimeException e) {
            String message = rootMessage(e);
            context.endAttempt(context.getVerificationError(), message);
            throw e;
        }
    }

    /**
     * 调用模型并写回上下文。修复轮次不叠加重试，避免成本成倍放大。
     */
    private void invokeModel(AnalysisContext context, boolean withRetry) {
        Mono<ChatResponse> call = Mono.fromCallable(() -> callModel(context))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(Duration.ofSeconds(timeoutSeconds));
        if (withRetry) {
            call = call.retryWhen(Retry.backoff(maxRetries, Duration.ofMillis(400))
                    .maxBackoff(Duration.ofSeconds(4))
                    .filter(e -> !(e instanceof IllegalArgumentException)));
        }
        ChatResponse response = call.block();
        context.setLastResponse(response);
        context.setRawOutput(textOf(response));
    }

    /**
     * 流式修复环路：只重跑结构化结果，失败也不影响已下发的正文。
     */
    private Mono<Void> repairStream(AnalysisContext context) {
        return Mono.defer(() -> {
            if (!repairPolicy.shouldRepair(context)) {
                return Mono.empty();
            }
            log.warn("流式结果未通过校验，触发第 {} 次修复：{}",
                    context.getRepairAttempts() + 1, context.getVerificationError());
            repairPolicy.prepareNext(context);
            context.beginAttempt();

            return Mono.fromCallable(() -> callModel(context))
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .doOnNext(response -> {
                        context.setLastResponse(response);
                        context.setRawOutput(textOf(response));
                        context.setRawResult(textOf(response));
                        RetrievalTraceRecorder.record(context, response);
                        pipeline.runAfter(context);
                        context.endAttempt(context.getVerificationError(), null);
                    })
                    .onErrorResume(error -> {
                        metrics.recordError(context.label());
                        String message = rootMessage(error);
                        log.warn("修复调用失败，保留正文并放弃结构化结果：{}", message);
                        context.setTraceErrorCode(ErrorClassifier.classify(error).code().name());
                        context.endAttempt(null, message);
                        context.setTraceError(message);
                        context.setVerificationIssues(List.of(new VerificationIssue(
                                VerificationIssue.Type.REPAIR_FAILED, "修复调用失败：" + message)));
                        return Mono.empty();
                    })
                    .then(Mono.defer(() -> repairStream(context)));
        });
    }

    /**
     * 修复后仍无法得到可信结果时，显式返回「证据不足」，而不是编一个中性比例。
     */
    private AnalyzeResponse insufficientEvidence(String reason) {
        AnalyzeResponse response = new AnalyzeResponse();
        response.setAutomationRatio(null);
        response.setSummary("证据不足，暂时无法给出可靠的任务自动化比例。"
                + (reason == null || reason.isBlank() ? "" : "校验未通过：" + reason + "。")
                + "请补充更具体的岗位职责、任务清单或工作流程后重试。");
        response.setRatioBasis("");
        response.setRatioDisclaimer(AnalysisResponseParser.DEFAULT_DISCLAIMER);
        response.setStatus(AnalysisStatus.INSUFFICIENT_EVIDENCE);
        return response;
    }

    private ChatResponse callModel(AnalysisContext context) {
        return chatClient.prompt()
                .system(context.getSystemPrompt())
                .user(context.getUserMessage())
                .toolContext(Map.of(AnalysisTraceSession.CONTEXT_KEY, context.getTraceSession()))
                .call()
                .chatResponse();
    }

    /**
     * 把管线产物转换成 SSE 事件：先补发正文尾部，再补发结构化结果。
     * 校验未通过时不发结构化事件，避免前端拿到不可信卡片。
     */
    private Flux<String> emit(AnalysisContext context) {
        String rest = context.getRestText();
        Flux<String> events;

        if (context.hasVerificationIssues()) {
            log.warn("结构化结果未通过校验，本次只返回正文：{}", context.getVerificationError());
            context.setTraceErrorCode(AnalysisErrorCode.INSUFFICIENT_EVIDENCE.name());
            events = rest.isEmpty() ? Flux.empty() : Flux.just(rest);
        } else {
            String resultJson = context.getResultJson();
            if (resultJson.isEmpty()) {
                log.warn("流式输出未包含结构化结果（模型未遵守分隔标记），本次只返回正文");
                events = rest.isEmpty() ? Flux.empty() : Flux.just(rest);
            } else {
                String resultEvent = RESULT_EVENT_PREFIX + resultJson;
                events = rest.isEmpty() ? Flux.just(resultEvent) : Flux.just(rest, resultEvent);
            }
        }

        // 正常完成时在这里落 trace，保证客户端收到结束信号前记录已存在；
        // doFinally 只作为异常/取消路径的兜底，finishTrace 幂等。
        traceStore.record(context.finishTrace(context.resolveTraceStatus(), context.getTraceError()));
        return events;
    }

    private static boolean hasUsage(ChatResponse response) {
        return response != null
                && response.getMetadata() != null
                && response.getMetadata().getUsage() != null;
    }

    /**
     * 构建系统提示词。保留该入口便于测试与外部排查，具体装配在 {@link AnalysisPromptBuilder}。
     */
    String buildSystemPrompt(boolean structured, boolean streaming) {
        return promptBuilder.build(structured, streaming);
    }

    /**
     * 供测试读取本次服务实例的 trace。
     */
    AnalysisTraceStore traceStore() {
        return traceStore;
    }

    /**
     * 解析 LLM 返回文本。保留该入口便于测试与外部排查，具体解析在 {@link AnalysisResponseParser}。
     */
    AnalyzeResponse parseResponse(String rawResponse) {
        return parser.parse(rawResponse);
    }

    /**
     * 压缩为单行 JSON。保留该入口便于测试与外部排查。
     */
    String compactJson(String json) {
        return parser.compactJson(json);
    }

    /**
     * 去掉模型可能添加的 Markdown 代码围栏。
     */
    static String extractJson(String raw) {
        return AnalysisResponseParser.extractJson(raw);
    }

    static String textOf(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getMessage() == null) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return message == null ? cause.getClass().getSimpleName() : message;
    }
}
