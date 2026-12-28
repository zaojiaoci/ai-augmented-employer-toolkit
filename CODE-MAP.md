# 代码地图：这套系统是怎么跑起来的

> 面向阅读代码的人。先看整体分层，再按请求链路读，最后查类职责表。
> 设计取舍见 [ARCHITECTURE.md](./ARCHITECTURE.md)，本文只回答「谁负责什么、请求怎么流转」。

## 1. 一句话定位

输入一段岗位描述，系统拆出「可自动化 / 可增强 / 必须人做」三类任务，推导自动化比例，再给出转岗路径；
整个过程被一层确定性工程包住：输入治理、RAG、限流、输出护栏、结果校验、修复环路、请求级追踪。

技术栈：Java 25、Spring Boot 4.2.1、Spring AI 2.1.1、Spring AI Alibaba 2.1.0.1、Maven。

## 2. 分层总览

```
┌──────────────────────────────────────────────────────────────┐
│ 浏览器：frontend/ 源码 → Vite 构建到 static/index.html（SSE + 结构化卡片）
└───────────────────────────┬──────────────────────────────────┘
                            │ HTTP
┌───────────────────────────▼──────────────────────────────────┐
│ Web 层                                                        │
│  RequestIdFilter → AccessControlFilter → AnalyzeController    │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│ 编排层 AnalyzeService                                         │
│  生成边界（call / stream） + 修复环路 + trace 落库             │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│ 管线层 AnalysisPipeline（before / after 两段 Stage）            │
│  validate → rate-limit → history → prompt  ┊  usage → memory   │
│  → stance → parse → verify → output-guard                     │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│ 能力层                                                        │
│  PromptBuilder / ResponseParser / Verifier / OutputGuard      │
│  KnowledgeBase / ConversationMemory / RateLimiter / Metrics   │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│ 基础设施                                                      │
│  ChatClient（RAG Advisor + SalaryTool）→ DashScope            │
│  VectorStore（SimpleVectorStore，可切 pgvector）               │
│  trace（AnalysisTraceStore） / security（SessionTokenService） │
└──────────────────────────────────────────────────────────────┘
```

依赖方向只有一个：Web → 编排 → 管线 → 能力 → 基础设施。
Stage 之间不互相调用，只读写 `AnalysisContext`；模型调用固定发生在 before 与 after 之间。

## 3. 请求生命周期

### 3.1 同步分析 `POST /api/analyze`

1. `RequestIdFilter` 读取/生成 `X-Request-Id`，写入 MDC 与响应头。
2. `AccessControlFilter` 判断路径：公开接口直接放行。
3. `AnalyzeController.analyze` 委托 `AnalyzeService.analyze`。
4. `AnalysisContext` 建立本次请求状态（含 requestId、trace session）。
5. `pipeline.runBefore`：校验清洗 → 限流 → 载入历史 → 装配提示词。
6. `ChatClient.call()`：RAG 检索 + 工具调用 + 模型生成。
7. `pipeline.runAfter`：用量 → 记忆（同步跳过）→ 立场（同步跳过）→ 解析 → 校验 → 输出护栏。
8. 校验失败：`prepareRepair` 把失败原因写回 user message，重跑一次生成；通过标记 `REPAIRED`。
9. 仍失败：返回 `INSUFFICIENT_EVIDENCE`，`automationRatio = null`，不编造数字。
10. 结束时把 `AnalysisTrace` 写入 `AnalysisTraceStore`（JSON 日志 + 内存环形缓存）。

### 3.2 流式分析 `POST /api/analyze/stream?sessionId=...`

1. 控制器先签发会话凭证 `X-Session-Token` 写进响应头。
2. 前置管线同上，随后开始第一次 trace attempt。
3. 模型流：文本片段 → `ResultSplitter.accept` 分离正文与 JSON →
   `OutputGuard.sanitize` 逐段脱敏 → SSE `data:` 下发。
4. 流结束时 tail：
   - 取走剩余正文与标记后的 JSON；
   - 执行 after 管线（用量 / 记忆 / 立场 / 解析 / 校验 / 护栏）；
   - 校验失败则**只重跑结构化结果**（不重发正文），最多 `max-repairs` 次；
   - 通过则补发 `[[RESULT]]{...}` 事件，否则只保留正文。
5. `doFinally` 兜底异常/取消的 trace；正常完成时 trace 在 `emit` 阶段已落。

### 3.3 追问

首轮之后 `SessionHistoryStage` 会载入历史，`firstTurn=false`：
- 不再注入 JSON 格式指令；
- `isStructuredExpected()=false`，校验与修复都跳过；
- 记忆只存自然语言正文，不把上一轮 JSON 塞回上下文。

### 3.4 会话历史与运维接口

- `GET /api/memory/{sessionId}`：需要 `X-Session-Token`，凭证由分析响应头下发。
- `GET /api/usage`、`GET /api/traces`、`GET /api/trace/{requestId}`、`POST /api/evaluate`：
  需要 `X-Admin-Token`；未配置 token 时只允许本机访问。
- `GET /actuator/metrics/**`：同样按管理员接口收口。

## 4. 包与类职责

### 4.1 根包

| 类 | 作用 |
|---|---|
| `AiAugmentedEmployerToolkitApplication` | Spring Boot 启动类，组件扫描入口。 |

### 4.2 `config`

| 类 | 作用 | 关键点 |
|---|---|---|
| `ChatClientConfig` | 装配全应用唯一的 `ChatClient` | 系统提示词、RAG Advisor、`SalaryTool` 只在这里注入一次 |
| `RagAdvisorFactory` | 决定检索策略 | 默认 `QuestionAnswerAdvisor`；开启 rerank 且有 `RerankModel` 时升级为 `RetrievalRerankAdvisor`，缺失则降级 |
| `SystemPrompt` | 提示词文本值对象 | 从 `classpath:prompts/analyze-prompt.txt` 加载 |
| `VectorStoreConfig` | 向量库选择 | 默认内存 `SimpleVectorStore`；配置 pgvector 后由自动配置接管 |
| `config/properties/*Properties` | 类型化配置 | `@ConfigurationProperties` record，集中 `app.analysis` / `app.rag` / `app.memory` / `app.rate-limit` / `app.security` / `app.trace` / `app.evaluation`，默认值与边界在 record 内收口 |
| `RequestIdFilter` | 请求 ID 入口 | 透传 `X-Request-Id` 或生成 UUID，写 MDC + 响应头，限制字符集防日志注入 |
| `AccessControlFilter` | 接口访问控制 | 运维接口校验管理员 token；会话接口校验 HMAC 凭证；未配置 token 时仅允许 loopback |
| `KnowledgeBaseHealthIndicator` | 就绪探针 | 知识库加载完成前 `/actuator/health/readiness` 返回 503，避免早到流量拿到空检索 |

### 4.3 `controller`

| 类 | 作用 |
|---|---|
| `AnalyzeController` | 所有 HTTP 入口：同步/流式分析、评测、用量、trace 回查、知识来源、会话记忆。负责参数校验、异常到状态码的映射、SSE 头与会话凭证签发。 |

### 4.4 `dto`

| 类 | 作用 |
|---|---|
| `AnalyzeRequest` | 分析请求体，核心字段 `jobDescription`。 |
| `LlmAnalysisPayload` | 模型输出载荷：只含模型应产出的六个字段，供 `BeanOutputConverter` 生成 schema，不混入服务端字段。 |
| `AnalyzeResponse` | 对外响应契约：模型字段 + 服务端注入的 `dataGuard`、`status`；由 `AnalyzeResponse.from(payload)` 装配。 |
| `TaskBreakdown` | 三类任务清单：`automatable` / `augmentable` / `humanOnly`。 |
| `TransitionPath` | 转岗路径：可迁移技能、建议岗位、能力缺口、鼓励语。 |
| `DataGuard` | 护栏结果：示意数据泄露、立场失当及命中的短语。 |
| `AnalysisStatus` | `OK / REPAIRED / INSUFFICIENT_EVIDENCE`，服务端注入。 |
| `EvaluateRequest` | 评测请求：岗位描述 + 可选的人工答案。 |

### 4.5 `service`：编排与核心能力

| 类 | 作用 | 关键点 |
|---|---|---|
| `AnalyzeService` | 总编排 | 只做三件事：跑管线、处理模型生成边界、执行修复环路；同时负责 trace 落库 |
| `ConversationMemory` | 会话记忆接口 | 供管线与控制器解耦 |
| `SpringAiConversationMemory` | 会话记忆 | 基于 Spring AI `MessageWindowChatMemory`；保留 TTL 与会话数上限，定时清理 |
| `InputValidator` | 输入治理 | 长度/空白校验、提示注入特征检测、用分隔符包裹不可信输入 |
| `RateLimiter` | 限流接口 | 管线只依赖接口，便于从单机令牌桶替换为 Redis/网关限流 |
| `TokenBucketRateLimiter` | 令牌桶限流 | 按客户端 IP + 模式分桶；带 key 数量上限，防内存膨胀 |
| `ClientKeyResolver` | 客户端标识 | 仅当 `remoteAddr` 是本机/内网代理时才信任 `X-Forwarded-For`，否则用 `remoteAddr`；非 Web 场景退化为 `global` |
| `RateLimitExceededException` | 限流异常 | 继承 `AnalysisException`，错误码 `RATE_LIMITED`，控制器统一映射为 429 |
| `JacksonConfig` | 共享 ObjectMapper | 解析器与 trace 使用同一套序列化规则；缺失 Boot 自动配置时兜底 |
| `ResultSplitter` | 流式分流器 | 用滑动窗口识别分隔标记，把正文与 JSON 分开，避免标记被截断 |
| `LlmUsageMetrics` | 全局用量指标 | 调用次数、prompt/completion token、错误数 |
| `KnowledgeBaseService` | 知识库装载 | 读取 `knowledge/*.md`，解析 front-matter 的 `credibility`，切块入向量库，并提供示意数据护栏与来源映射 |
| `IllustrativeDataGuard` | 示意数据硬护栏 | 召回 `illustrative` 片段后，建立其数值黑名单，输出命中即脱敏 |
| `StanceGuard` | 立场护栏 | 检测「被替代 / 裁员 / 淘汰」式表述，默认只告警不改写自由文本 |
| `AnalysisEvaluator` | LLM-as-judge | 相关性 + 忠实度 + 转岗质量三个维度；默认关闭，避免进入用户请求链路 |
| `TransitionQualityJudge` | 转岗建议评分器 | 按一致性 / 可操作性 / 立场 rubric 打分，解析失败降级为中性 0.5 |

### 4.5.1 `service.error`：错误契约

| 类 | 作用 |
|---|---|
| `AnalysisErrorCode` | `VALIDATION / RATE_LIMITED / MODEL_TIMEOUT / MODEL_ERROR / INSUFFICIENT_EVIDENCE / EVALUATION_DISABLED`，每个码自带 HTTP 状态与标题。 |
| `AnalysisException` | 带错误码的业务异常；Controller 统一映射为 `ProblemDetail`，trace 记录 `errorCode`。 |
| `ErrorClassifier` | 把上游异常归一：明确超时 → `MODEL_TIMEOUT`，校验 → `VALIDATION`，其余 → `MODEL_ERROR`。

### 4.5.2 `service.rag`：可信度上下文

| 类 | 作用 |
|---|---|
| `CredibilityContextVectorStore` | 装饰检索出口：每条片段前置 `[来源 | 可信度]`；决策类查询追加 `credibility != 'illustrative'` 过滤。 |
| `QueryIntent` | 用关键词判断问题是否属于决策类（替代率、裁员、转岗、薪资等）。 |

### 4.6 `service.pipeline`：管线骨架与协作者

| 类 | 作用 |
|---|---|
| `AnalysisPipeline` | 持有 before/after 两组 Stage，按序执行；模型调用是两组之间的边界。 |
| `AnalysisStage` | 阶段接口：`name()` + `execute(context)`。 |
| `AnalysisContext` | 单次请求的可变状态：输入、历史、提示词、模型响应、正文、JSON、修复次数、校验问题列表、promptVersion、trace session。 |
| `AnalysisPromptBuilder` | 装配系统提示词；需要结构化输出时追加 `BeanOutputConverter` schema 与流式标记约定；按问题类型生成修复提示；提供提示词内容哈希。 |
| `AnalysisResponseParser` | 严格解析：无法解析返回 `null`，不伪造 0.5；负责单行 JSON 压缩与护栏后重序列化。 |
| `AnalysisVerifier` | 确定性校验规则链：收集全部问题（字段完整性、比例范围、比例自洽、转岗路径），而不是命中第一条就返回。 |
| `VerificationIssue` | 一条校验问题：`PARSE_FAILURE / MISSING_FIELD / INVALID_VALUE / RATIO_MISMATCH / REPAIR_FAILED`。 |
| `VerificationRule` | 单条校验规则接口，便于新增规则与单独测试。 |
| `RepairPolicy` | 同步/流式共用的修复策略：是否修复、按问题类型生成提示、清理上一轮产物。 |
| `OutputGuard` | 输出层两道护栏：示意数据脱敏 + 立场检测，并把结果写入 `DataGuard`。 |

### 4.7 `service.pipeline.stage`：十个阶段

| 阶段 | 阶段名 | 职责 |
|---|---|---|
| `InputValidationStage` | `validate-input` | 调用 `InputValidator` 清洗输入。 |
| `RateLimitStage` | `rate-limit` | 按客户端 IP + 模式分桶取令牌；先检查全局日 token 预算，失败抛 429。 |
| `SessionHistoryStage` | `load-history` | 载入历史并判定是否首轮。 |
| `PromptAssemblyStage` | `assemble-prompt` | 装配 system/user message，保存未修复的原始 user message。 |
| `UsageMetricsStage` | `record-usage` | 把本次 token 写入 trace attempt，同时累计全局指标。 |
| `ConversationMemoryStage` | `write-memory` | 流式首轮写入记忆；修复轮跳过，避免一条回答存两次。 |
| `StanceGuardStage` | `check-stance` | 对流式可见正文做立场告警（正文已下发，无法回改）。 |
| `ResultParsingStage` | `parse-result` | 解析结构化结果；修复轮把状态标记为 `REPAIRED`。 |
| `VerifyStage` | `verify-result` | 调用 `AnalysisVerifier`，收集全部问题写入上下文；追问轮跳过。 |
| `OutputGuardStage` | `apply-output-guard` | 脱敏正文尾部、对结构化结果施加护栏并重新序列化。 |

### 4.8 `service.trace`：请求级追踪

| 类 | 作用 |
|---|---|
| `AnalysisTrace` | 不可变快照：requestId、模式、状态、耗时、每次尝试（耗时/token/校验原因/错误）、错误码、模型名、温度、promptVersion、RAG 召回、工具调用。 |
| `AnalysisTraceSession` | 单请求尝试状态机：开/关 attempt、累计 token、记录召回与工具调用、幂等产出快照。 |
| `AnalysisTraceStore` | 一条 JSON 日志 + 最近 N 条内存记录；支持按 requestId 回查。 |
| `RetrievalTraceRecorder` | 从 `ChatResponse` 元数据提取 RAG 召回（docId/source/credibility）与模型名。 |
| `RetrievedDocument` | 一条召回元数据，不含正文。 |
| `ToolCall` | 一次工具调用的名称、参数摘要、耗时、成败。 |
| `TokenUsage` | prompt/completion/total token 值对象，从 `ChatResponse` 提取。 |
| `TraceStatus` | `OK / REPAIRED / INSUFFICIENT_EVIDENCE / ERROR / CANCELLED`。 |
| `RequestIds` | 从 MDC 读取 requestId，校验字符集，缺失时生成。 |

### 4.9 `service.security`

| 类 | 作用 |
|---|---|
| `SessionTokenService` | 用 HMAC-SHA256 为 sessionId 签发/校验会话凭证；密钥未配置时生成进程级随机密钥。 |

### 4.10 `tool`

| 类 | 作用 |
|---|---|
| `SalaryTool` | 暴露给模型的薪资查询工具；通过 `ToolContext` 把调用名称、参数摘要、耗时与成败写回请求 trace。 |

### 4.11 `resources`

| 路径 | 作用 |
|---|---|
| `application.yml` | 模型、RAG、记忆、限流、修复、评测、安全、trace 配置。 |
| `prompts/analyze-prompt.txt` | 系统提示词：角色、任务拆解规则、可信度规则、输出约束。 |
| `knowledge/*.md` | 知识库；front-matter 的 `credibility` 决定片段是 `reported` 还是 `illustrative`。 |
| `frontend/` | Vite + ES modules 前端源码：SSE 解析、结果渲染、凭证存储；`npm run build` 输出到 static |

## 5. 关键数据流

```
knowledge/*.md
  → KnowledgeBaseService（front-matter + 切块）
  → VectorStore
  → QuestionAnswerAdvisor / RetrievalRerankAdvisor
  → 上下文注入 Prompt
  → ChatClient
  → (正文, JSON)
  → ResultSplitter → SSE 正文
  → AnalysisResponseParser → LlmAnalysisPayload → AnalyzeResponse
  → AnalysisVerifier → 通过 / 修复 / 证据不足
  → OutputGuard → DataGuard
  → AnalysisTraceStore
```

## 6. 配置矩阵

默认值与合法边界统一收口在 `config/properties` 的 record 中（含 `@DefaultValue` 与紧凑构造器校验），`application.yml` 只负责环境变量映射。

| 配置 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `AI_DASHSCOPE_API_KEY` | 同名 | 空 | DashScope 密钥 |
| `ANALYZE_MODEL` | 同名 | `qwen-plus` | 对话模型 |
| `app.rag.top-k` | `APP_RAG_TOP_K` | 5 | 向量召回条数 |
| `app.rag.similarity-threshold` | `APP_RAG_SIMILARITY_THRESHOLD` | 0.6 | 相似度阈值 |
| `app.rag.rerank-enabled` | `APP_RAG_RERANK_ENABLED` | false | 是否启用 rerank |
| `app.memory.max-messages` | `APP_MEMORY_MAX_MESSAGES` | 16 | 会话窗口 |
| `app.memory.ttl-minutes` | `APP_MEMORY_TTL_MINUTES` | 60 | 会话 TTL |
| `app.memory.max-sessions` | `APP_MEMORY_MAX_SESSIONS` | 5000 | 最大会话数 |
| `app.memory.cleanup-interval-ms` | `APP_MEMORY_CLEANUP_INTERVAL_MS` | 600000 | 过期会话清理间隔 |
| `app.rate-limit.capacity` | `APP_RATE_LIMIT_CAPACITY` | 20 | 单客户端令牌桶容量 |
| `app.rate-limit.refill-per-minute` | `APP_RATE_LIMIT_REFILL_PER_MINUTE` | 10 | 单客户端每分钟补充令牌 |
| `app.rate-limit.max-tracked-keys` | `APP_RATE_LIMIT_MAX_TRACKED_KEYS` | 10000 | 限流 key 上限 |
| `app.rate-limit.daily-token-budget` | `APP_RATE_LIMIT_DAILY_TOKEN_BUDGET` | 2000000 | 全局日 token 预算 |
| `app.analysis.max-retries` | `APP_ANALYSIS_MAX_RETRIES` | 2 | 传输层重试 |
| `app.analysis.max-repairs` | `APP_ANALYSIS_MAX_REPAIRS` | 1 | 校验失败后的修复次数 |
| `app.evaluation.enabled` | `APP_EVALUATION_ENABLED` | false | LLM-as-judge 开关 |
| `app.security.admin-token` | `APP_SECURITY_ADMIN_TOKEN` | 空 | 运维接口凭证；为空时仅本机可访问 |
| `app.security.session-secret` | `APP_SECURITY_SESSION_SECRET` | 空 | 会话凭证签名密钥；为空时随机生成 |
| `app.trace.max-records` | `APP_TRACE_MAX_RECORDS` | 200 | 内存 trace 条数 |

## 7. 安全边界

| 接口 | 访问要求 |
|---|---|
| `POST /api/analyze`、`POST /api/analyze/stream` | 公开 |
| `GET /api/knowledge/sources` | 公开（前端渲染可信度标签需要） |
| `GET/DELETE /api/memory/{sessionId}` | 需要 `X-Session-Token`，由分析响应头下发 |
| `GET /api/usage`、`GET /api/traces`、`GET /api/trace/{id}` | 需要 `X-Admin-Token` |
| `POST /api/evaluate` | 需要 `X-Admin-Token` |
| `GET /actuator/metrics/**` | 需要 `X-Admin-Token` |
| `GET /actuator/health`、`/health/liveness`、`/health/readiness` | 公开，供探活与就绪判定 |

未配置 `APP_SECURITY_ADMIN_TOKEN` 时，运维接口只允许 `127.0.0.1 / ::1` 访问，避免公网裸奔。
管理员 token 永远不下发前端；会话凭证只对单个 sessionId 有效，不能横向读取其他会话。

## 8. 测试地图

| 测试 | 覆盖 |
|---|---|
| `AnalyzeServiceTest` | 校验、限流、解析、修复环路、流式分流、记忆、用量、trace |
| `AnalysisVerifierTest` | 校验规则纯逻辑 |
| `AnalysisTraceStoreTest` | 环形缓存、按 ID 回查、容量淘汰 |
| `AccessControlFilterTest` | 管理员端点、会话端点、公开端点、loopback 策略 |
| `SessionTokenServiceTest` | 凭证签发/校验/防伪造 |
| `AnalyzeControllerTest` | HTTP 契约、异常映射、SSE、status 字段 |
| `KnowledgeBaseServiceTest` | front-matter 解析、可信度分级、示意数据护栏 |
| `InputValidatorTest` / `TokenBucketRateLimiterTest` / `ClientKeyResolverTest` | 输入治理、限流与客户端标识（仅可信代理的 `X-Forwarded-For` 生效） |
| `CredibilityContextVectorStoreTest` / `QueryIntentTest` | 来源与可信度标注、决策类查询过滤 `illustrative` |
| `ResultSplitterTest` | 流式标记拆分与窗口边界 |
| `IllustrativeDataGuardTest` / `StanceGuardTest` | 两道输出护栏 |
| `LlmUsageMetricsTest` | 指标累计 |
| `AnalysisEvaluatorTest` / `TransitionQualityJudgeTest` | LLM-as-judge 与 rubric |
| `RagAdvisorFactoryTest` / `RerankCapabilityIntegrationTest` | 检索策略与降级 |
| `FollowUpBehaviorLiveTest` / `AnalysisEvaluationLiveTest` | 需真实 API Key 的端到端用例 |

## 9. 推荐阅读顺序

1. `AnalyzeController`：先看对外契约和请求入口。
2. `AnalyzeService`：看生成边界、修复环路、trace 落库。
3. `AnalysisPipeline` + `AnalysisStage`：理解「阶段只读写上下文」。
4. 十个 Stage：按 before/after 顺序读，重点看 `ResultParsingStage`、`VerifyStage`、`OutputGuardStage`。
5. `AnalysisContext`：回头再看，它串起了所有状态。
6. `KnowledgeBaseService` + `RagAdvisorFactory`：理解 RAG 与可信度分级。
7. `AnalysisTraceStore` + `AccessControlFilter`：理解可观测性与安全边界。
8. `AnalysisEvaluator` + `TransitionQualityJudge`：理解「提示词改动怎么量化」。

## 10. 已知边界

- 会话记忆与 trace 都在进程内，重启即丢；多实例部署需要外置到 Redis/数据库。
- 默认向量库是内存实现，启动时重新嵌入知识库；生产建议切 pgvector 并做去重。
- 模型输出仍可能语义不准确，`verify` 只保证结构与业务自洽，不保证事实正确。
- 运维接口是单 token 模型，适合单人/小团队；多用户场景应升级为账号体系与 RBAC。
