package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 会话记忆配置，对应 {@code app.memory.*}。
 */
@ConfigurationProperties(prefix = "app.memory")
public record MemoryProperties(
        @DefaultValue("16") int maxMessages,
        @DefaultValue("60") long ttlMinutes,
        @DefaultValue("5000") int maxSessions) {

    public MemoryProperties {
        maxMessages = Math.max(2, maxMessages);
        ttlMinutes = Math.max(1, ttlMinutes);
        maxSessions = Math.max(1, maxSessions);
    }
}
