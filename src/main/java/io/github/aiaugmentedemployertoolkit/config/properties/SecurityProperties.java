package io.github.aiaugmentedemployertoolkit.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 访问控制配置，对应 {@code app.security.*}。
 */
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
        @DefaultValue("") String adminToken,
        @DefaultValue("") String sessionSecret) {

    public SecurityProperties {
        adminToken = adminToken == null ? "" : adminToken.trim();
        sessionSecret = sessionSecret == null ? "" : sessionSecret.trim();
    }
}
