package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 请求级 trace 配置，对应 {@code app.trace.*}。
 */
@ConfigurationProperties(prefix = "app.trace")
public record TraceProperties(
        @DefaultValue("200") int maxRecords) {

    public TraceProperties {
        maxRecords = Math.max(1, maxRecords);
    }
}
