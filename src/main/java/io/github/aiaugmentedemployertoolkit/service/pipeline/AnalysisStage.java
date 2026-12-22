package io.github.aiaugmentedemployertoolkit.service.pipeline;

/**
 * 分析管线中的一个阶段。
 * <p>
 * 阶段只做一件事：读取并修改 {@link AnalysisContext}。
 * 不允许阶段之间直接调用，也不允许阶段自己发起模型调用——模型调用是管线中
 * {@code runBefore} 与 {@code runAfter} 之间的生成边界，由服务层负责。
 */
public interface AnalysisStage {

    /**
     * 阶段名称，用于启动日志与后续链路追踪。
     */
    String name();

    /**
     * 执行阶段逻辑。失败时直接抛出异常，由调用方决定如何映射为响应。
     */
    void execute(AnalysisContext context);
}
