package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalysisStatus;
import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.service.trace.AnalysisTrace;
import io.github.aiaugmentedemployertoolkit.service.trace.AnalysisTraceSession;
import io.github.aiaugmentedemployertoolkit.service.trace.TokenUsage;
import io.github.aiaugmentedemployertoolkit.service.trace.TraceStatus;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;

import java.util.List;

/**
 * 一次分析请求在管线内流转的上下文。
 * <p>
 * 管线各阶段只读写这个对象，不再互相调用；这样每个阶段都能被单独测试，
 * 也能在出问题时把「哪一步产出了什么」完整打印出来。
 */
public class AnalysisContext {

    /** 调用模式：同步返回结构化结果，或流式返回正文 + 结构化事件 */
    public enum Mode { SYNC, STREAM }

    private final Mode mode;
    private final String sessionId;
    private final String rawInput;
    private final AnalysisTraceSession traceSession;

    /** 导致本次请求失败的原因，仅用于 trace，不进入响应体 */
    private String traceError;

    /** 失败原因的错误码，用于 trace 分类；成功时为 null */
    private String traceErrorCode;

    /** 校验清洗后的输入 */
    private String input = "";

    /** 会话历史，仅在流式多轮时非空 */
    private List<Message> history = List.of();

    /** 是否首轮：只有首轮才注入结构化输出格式要求 */
    private boolean firstTurn = true;

    private String systemPrompt = "";
    private String userMessage = "";

    /** 原始 user message（不含修复提示），修复轮次在此基础上追加，避免多轮叠加 */
    private String baseUserMessage = "";

    /** 已执行的修复次数 */
    private int repairAttempts;

    /** 校验未通过的问题列表；空表示通过 */
    private List<VerificationIssue> verificationIssues = List.of();

    /** 客户端标识（IP），用于按客户端限流；非 Web 场景为 global */
    private String clientKey = "global";

    /** 本次使用的系统提示词版本（内容哈希前 8 位） */
    private String promptVersion = "";

    /** 本次生成使用的模型响应（含 usage），用于用量统计 */
    private ChatResponse lastResponse;

    /** 模型原始输出：同步为完整文本，流式为完整可见正文 */
    private String rawOutput = "";

    /** 流式输出中标记之后的结构化 JSON 原文 */
    private String rawResult = "";

    /** 流式过程中已下发的可见正文（仅存自然语言，不含 JSON） */
    private String visibleText = "";

    /** 流式结束时尚未下发的正文尾部 */
    private String restText = "";

    /** 最终要发给前端的结构化 JSON（已压缩为单行、已过护栏） */
    private String resultJson = "";

    /** 解析后的结构化结果 */
    private AnalyzeResponse response;

    public AnalysisContext(Mode mode, String sessionId, String rawInput, String requestId) {
        this.mode = mode == null ? Mode.SYNC : mode;
        this.sessionId = sessionId;
        this.rawInput = rawInput;
        this.traceSession = new AnalysisTraceSession(requestId, this.mode.name(), sessionId);
    }

    /**
     * 请求级追踪 ID，与响应头 {@code X-Request-Id} 一致。
     */
    public String getRequestId() {
        return traceSession.requestId();
    }

    public AnalysisTraceSession getTraceSession() {
        return traceSession;
    }

    public void beginAttempt() {
        traceSession.beginAttempt();
    }

    public void recordUsage(TokenUsage usage) {
        traceSession.recordUsage(usage);
    }

    public void endAttempt(String verificationError, String error) {
        traceSession.endAttempt(verificationError, error);
    }

    /**
     * 结束追踪并产出快照；重复调用只返回一次非 null。
     */
    public AnalysisTrace finishTrace(TraceStatus status, String error) {
        return traceSession.finish(status, error);
    }

    /**
     * 根据最终响应推断 trace 状态。追问没有结构化结果属于正常，不算证据不足。
     */
    public TraceStatus resolveTraceStatus() {
        if (!verificationIssues.isEmpty() && isStructuredExpected()) {
            return TraceStatus.INSUFFICIENT_EVIDENCE;
        }
        if (response == null) {
            return isStructuredExpected() ? TraceStatus.INSUFFICIENT_EVIDENCE : TraceStatus.OK;
        }
        AnalysisStatus status = response.getStatus();
        if (status == AnalysisStatus.REPAIRED) {
            return TraceStatus.REPAIRED;
        }
        if (status == AnalysisStatus.INSUFFICIENT_EVIDENCE) {
            return TraceStatus.INSUFFICIENT_EVIDENCE;
        }
        return TraceStatus.OK;
    }

    public String getTraceError() {
        return traceError;
    }

    public void setTraceError(String traceError) {
        this.traceError = traceError;
    }

    public String getTraceErrorCode() {
        return traceErrorCode;
    }

    public void setTraceErrorCode(String traceErrorCode) {
        this.traceErrorCode = traceErrorCode;
        this.traceSession.setErrorCode(traceErrorCode);
    }

    /**
     * 用量与错误统计使用的标签，与调用模式一一对应。
     */
    public String label() {
        return mode == Mode.STREAM ? "analyze-stream" : "analyze";
    }

    public boolean isStreaming() {
        return mode == Mode.STREAM;
    }

    /**
     * 本轮是否期望结构化结果：同步调用总是期望；流式只有首轮期望，追问是自由文本。
     */
    public boolean isStructuredExpected() {
        return !isStreaming() || firstTurn;
    }

    public Mode getMode() {
        return mode;
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getRawInput() {
        return rawInput;
    }

    public String getInput() {
        return input;
    }

    public void setInput(String input) {
        this.input = input == null ? "" : input;
    }

    public List<Message> getHistory() {
        return history;
    }

    public void setHistory(List<Message> history) {
        this.history = history == null ? List.of() : history;
    }

    public boolean isFirstTurn() {
        return firstTurn;
    }

    public void setFirstTurn(boolean firstTurn) {
        this.firstTurn = firstTurn;
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    public void setSystemPrompt(String systemPrompt) {
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
    }

    public String getUserMessage() {
        return userMessage;
    }

    public void setUserMessage(String userMessage) {
        this.userMessage = userMessage == null ? "" : userMessage;
    }

    public String getBaseUserMessage() {
        return baseUserMessage;
    }

    public void setBaseUserMessage(String baseUserMessage) {
        this.baseUserMessage = baseUserMessage == null ? "" : baseUserMessage;
    }

    public int getRepairAttempts() {
        return repairAttempts;
    }

    public List<VerificationIssue> getVerificationIssues() {
        return verificationIssues;
    }

    public void setVerificationIssues(List<VerificationIssue> verificationIssues) {
        this.verificationIssues = verificationIssues == null ? List.of() : List.copyOf(verificationIssues);
    }

    public boolean hasVerificationIssues() {
        return !verificationIssues.isEmpty();
    }

    /**
     * 供 trace 与日志使用的合并文案；通过时返回 null。
     */
    public String getVerificationError() {
        if (verificationIssues.isEmpty()) {
            return null;
        }
        return String.join("；", verificationIssues.stream().map(VerificationIssue::message).toList());
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public String getClientKey() {
        return clientKey;
    }

    public void setClientKey(String clientKey) {
        this.clientKey = clientKey == null || clientKey.isBlank() ? "global" : clientKey;
    }

    public void setPromptVersion(String promptVersion) {
        this.promptVersion = promptVersion == null ? "" : promptVersion;
    }

    /**
     * 进入修复轮次：清掉上一次的解析产物，把按问题类型生成的修复提示追加到 user message。
     * <p>
     * 修复提示放在不可信输入分隔符之外，避免模型把校验反馈当成待分析素材。
     */
    public void prepareRepair(String instruction) {
        this.repairAttempts++;
        this.verificationIssues = List.of();
        this.response = null;
        this.resultJson = "";
        this.rawOutput = "";
        this.rawResult = "";
        this.userMessage = baseUserMessage + "\n\n" + instruction;
    }

    public ChatResponse getLastResponse() {
        return lastResponse;
    }

    public void setLastResponse(ChatResponse lastResponse) {
        this.lastResponse = lastResponse;
    }

    public String getRawOutput() {
        return rawOutput;
    }

    public void setRawOutput(String rawOutput) {
        this.rawOutput = rawOutput == null ? "" : rawOutput;
    }

    public String getRawResult() {
        return rawResult;
    }

    public void setRawResult(String rawResult) {
        this.rawResult = rawResult == null ? "" : rawResult;
    }

    public String getVisibleText() {
        return visibleText;
    }

    public void setVisibleText(String visibleText) {
        this.visibleText = visibleText == null ? "" : visibleText;
    }

    public String getRestText() {
        return restText;
    }

    public void setRestText(String restText) {
        this.restText = restText == null ? "" : restText;
    }

    public String getResultJson() {
        return resultJson;
    }

    public void setResultJson(String resultJson) {
        this.resultJson = resultJson == null ? "" : resultJson;
    }

    public AnalyzeResponse getResponse() {
        return response;
    }

    public void setResponse(AnalyzeResponse response) {
        this.response = response;
    }
}
