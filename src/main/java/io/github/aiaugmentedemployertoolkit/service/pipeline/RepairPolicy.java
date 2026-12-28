package io.github.aiaugmentedemployertoolkit.service.pipeline;

/**
 * 修复轮次的统一策略。
 * <p>
 * 同步与流式两条链路共用这里的「是否修复」与「如何准备下一轮」，
 * 避免次数、提示词和状态清理逻辑各写一遍后逐渐漂移。
 */
public final class RepairPolicy {

    private final int maxRepairs;
    private final AnalysisPromptBuilder promptBuilder;

    public RepairPolicy(int maxRepairs, AnalysisPromptBuilder promptBuilder) {
        this.maxRepairs = Math.max(0, maxRepairs);
        this.promptBuilder = promptBuilder;
    }

    public boolean shouldRepair(AnalysisContext context) {
        return context.isStructuredExpected()
                && context.hasVerificationIssues()
                && context.getVerificationIssues().stream()
                        .noneMatch(issue -> issue.type() == VerificationIssue.Type.REPAIR_FAILED)
                && context.getRepairAttempts() < maxRepairs;
    }

    /**
     * 清理上一轮解析产物，按问题类型生成修复提示，并切换为「只输出 JSON」的系统提示。
     */
    public void prepareNext(AnalysisContext context) {
        String instruction = promptBuilder.repairInstruction(context.getVerificationIssues());
        context.prepareRepair(instruction);
        context.setSystemPrompt(promptBuilder.build(true, false));
    }
}
