package io.github.aiaugmentedemployertoolkit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 共享 Jackson 配置。
 * <p>
 * 解析器与 trace 落地必须使用同一套序列化规则；没有现成 {@code ObjectMapper} bean 时
 * （例如仅引入 Spring AI、未引入 Web Jackson 自动配置的场景）由这里兜底。
 */
@Configuration
public class JacksonConfig {

    @Bean
    @ConditionalOnMissingBean(ObjectMapper.class)
    public ObjectMapper objectMapper() {
        return new ObjectMapper().findAndRegisterModules();
    }
}
