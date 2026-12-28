package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.InputValidator;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisPromptBuilder;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 装配本轮的 system prompt 与 user message。
 * <p>
 * 规则属于 system，数据属于 user：用户输入只做标记包裹，不混入任何元说明。
 */
public final class PromptAssemblyStage implements AnalysisStage {

    private final AnalysisPromptBuilder promptBuilder;
    private final InputValidator validator;

    public PromptAssemblyStage(AnalysisPromptBuilder promptBuilder, InputValidator validator) {
        this.promptBuilder = promptBuilder;
        this.validator = validator;
    }

    @Override
    public String name() {
        return "assemble-prompt";
    }

    @Override
    public void execute(AnalysisContext context) {
        context.setPromptVersion(promptBuilder.promptVersion());
        context.getTraceSession().setPromptVersion(promptBuilder.promptVersion());
        context.setSystemPrompt(promptBuilder.build(context.isFirstTurn(), context.isStreaming()));
        String wrappedInput = validator.wrapAsUntrusted(context.getInput());
        context.setBaseUserMessage(wrappedInput);
        context.setUserMessage(wrappedInput);
    }
}
