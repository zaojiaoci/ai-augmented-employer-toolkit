package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 令牌桶限流配置，对应 {@code app.rate-limit.*}。
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        @DefaultValue("20") int capacity,
        @DefaultValue("10") double refillPerMinute,
        @DefaultValue("10000") int maxTrackedKeys,
        @DefaultValue("2000000") long dailyTokenBudget) {

    public RateLimitProperties {
        capacity = Math.max(1, capacity);
        refillPerMinute = Math.max(0.1, refillPerMinute);
        maxTrackedKeys = Math.max(1, maxTrackedKeys);
        dailyTokenBudget = Math.max(1, dailyTokenBudget);
    }
}
