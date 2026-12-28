package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 评测开关配置，对应 {@code app.evaluation.*}。
 */
@ConfigurationProperties(prefix = "app.evaluation")
public record EvaluationProperties(
        @DefaultValue("false") boolean enabled) {
}
