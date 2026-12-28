package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 分析调用相关配置，对应 {@code app.analysis.*}。
 */
@ConfigurationProperties(prefix = "app.analysis")
public record AnalysisProperties(
        @DefaultValue("120") long timeoutSeconds,
        @DefaultValue("180") long streamTimeoutSeconds,
        @DefaultValue("2") int maxRetries,
        @DefaultValue("1") int maxRepairs,
        @DefaultValue("2000") int maxInputLength) {

    public AnalysisProperties {
        timeoutSeconds = Math.max(1, timeoutSeconds);
        streamTimeoutSeconds = Math.max(1, streamTimeoutSeconds);
        maxRetries = Math.max(0, maxRetries);
        maxRepairs = Math.max(0, maxRepairs);
        maxInputLength = Math.max(1, maxInputLength);
    }
}
