package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 结构化结果校验。
 * <p>
 * 校验失败只把原因写入上下文，不在这里决定重试——是否修复、修复几次由服务层控制，
 * 阶段本身保持无状态、可单独测试。
 * <p>
 * 追问轮次不期望结构化输出，直接跳过，避免把正常追问误判为失败。
 */
public final class VerifyStage implements AnalysisStage {

    private static final Logger log = LoggerFactory.getLogger(VerifyStage.class);

    private final AnalysisVerifier verifier;

    public VerifyStage(AnalysisVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    public String name() {
        return "verify-result";
    }

    @Override
    public void execute(AnalysisContext context) {
        if (!context.isStructuredExpected()) {
            context.setVerificationError(null);
            return;
        }
        String error = verifier.verify(context.getResponse());
        context.setVerificationError(error);
        if (error != null) {
            log.warn("结构化结果未通过校验（修复次数={}）：{}", context.getRepairAttempts(), error);
        }
    }
}
