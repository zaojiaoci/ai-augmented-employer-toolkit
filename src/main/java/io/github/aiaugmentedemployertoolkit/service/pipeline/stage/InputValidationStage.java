package io.github.aiaugmentedemployertoolkit.service.pipeline.stage;

import io.github.aiaugmentedemployertoolkit.service.InputValidator;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisContext;
import io.github.aiaugmentedemployertoolkit.service.pipeline.AnalysisStage;

/**
 * 输入校验与清洗。
 * <p>
 * 失败抛 {@link IllegalArgumentException}，由控制层映射为 400；
 * 流式调用由服务层包装成 {@code Flux.error}，保持原有错误语义。
 */
public final class InputValidationStage implements AnalysisStage {

    private final InputValidator validator;

    public InputValidationStage(InputValidator validator) {
        this.validator = validator;
    }

    @Override
    public String name() {
        return "validate-input";
    }

    @Override
    public void execute(AnalysisContext context) {
        context.setInput(validator.validate(context.getRawInput()));
    }
}
