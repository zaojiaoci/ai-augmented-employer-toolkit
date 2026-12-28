package io.github.aiaugmentedemployertoolkit.config;

import io.github.aiaugmentedemployertoolkit.service.KnowledgeBaseService;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * 知识库就绪探针。
 * <p>
 * {@link KnowledgeBaseService} 在 {@code ApplicationRunner} 阶段加载知识库，
 * 此时 Tomcat 已经开始接收请求，但向量库里还没有文档——早到的请求会检索到空上下文。
 * 这里把「加载完成」暴露成 {@code /actuator/health/readiness}，
 * 让负载均衡/网关在知识库就绪前不转发流量。
 */
@Component
public class KnowledgeBaseHealthIndicator implements HealthIndicator {

    private final KnowledgeBaseService knowledgeBaseService;

    public KnowledgeBaseHealthIndicator(KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
    }

    @Override
    public Health health() {
        if (!knowledgeBaseService.isReady()) {
            return Health.down().withDetail("reason", "知识库加载中").build();
        }
        return Health.up()
                .withDetail("sources", knowledgeBaseService.credibilityBySource().size())
                .build();
    }
}
